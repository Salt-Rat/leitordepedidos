import { createServer } from 'node:http';
import { createRemoteJWKSet, jwtVerify } from 'jose';

const port = Number(process.env.PORT || 8080);
const issuer = required('OIDC_ISSUER');
const jwksUrl = required('OIDC_JWKS_URL');
const audience = required('OIDC_AUDIENCE');
const googleApiKey = required('GOOGLE_ROUTES_API_KEY');
const allowedSubjects = new Set(required('ROUTES_ALLOWED_SUBJECTS').split(',').map((value) => value.trim()).filter(Boolean));
const maxCalls = positiveInt(process.env.ROUTES_MAX_CALLS, 100);
const maxCallsPerUser = positiveInt(process.env.ROUTES_MAX_CALLS_PER_USER, 25);
const jwks = createRemoteJWKSet(new URL(jwksUrl));
const attempts = new Map();
const callsByUser = new Map();
let calls = 0;

function required(name) {
  const value = process.env[name]?.trim();
  if (!value) throw new Error(`Missing required environment variable: ${name}`);
  return value;
}

function positiveInt(value, fallback) {
  const number = Number(value ?? fallback);
  if (!Number.isSafeInteger(number) || number < 1) throw new Error('Call limits must be positive integers.');
  return number;
}

function send(response, status, body) {
  response.writeHead(status, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' });
  response.end(JSON.stringify(body));
}

async function readJson(request) {
  let body = '';
  for await (const chunk of request) {
    body += chunk;
    if (body.length > 64 * 1024) throw Object.assign(new Error('Request is too large.'), { status: 413 });
  }
  try { return JSON.parse(body); }
  catch { throw Object.assign(new Error('Invalid JSON.'), { status: 400 }); }
}

function addressText(value) {
  if (typeof value === 'string' && value.trim()) return value.trim();
  if (value && typeof value === 'object' && !Array.isArray(value)) {
    const text = Object.values(value).filter((part) => typeof part === 'string' && part.trim()).join(', ');
    if (text) return text;
  }
  return '';
}

function validate(body) {
  if (!body || typeof body !== 'object' || Array.isArray(body)) throw Object.assign(new Error('Invalid route request.'), { status: 400 });
  if (!Number.isSafeInteger(body.revision) || body.revision < 0) throw Object.assign(new Error('Invalid route revision.'), { status: 400 });
  if (body.mode !== 'DRIVE') throw Object.assign(new Error('Only DRIVE routes are supported.'), { status: 400 });
  const origin = addressText(body.origin);
  const destination = body.destination;
  const destinationAddress = addressText(destination?.address ?? destination);
  const stops = body.stops;
  if (!origin || !destinationAddress || !Array.isArray(stops) || stops.length > 25) {
    throw Object.assign(new Error('Origin, destination and up to 25 stops are required.'), { status: 400 });
  }
  if (stops.some((stop) => !stop || typeof stop.id !== 'string' || !stop.id || !addressText(stop.address))) {
    throw Object.assign(new Error('Every stop needs an ID and address.'), { status: 400 });
  }
  const ids = stops.map((stop) => stop.id);
  if (new Set(ids).size !== ids.length) throw Object.assign(new Error('Stop IDs must be unique.'), { status: 400 });
  return { origin, destinationAddress, stops };
}

async function authenticate(request) {
  const match = /^Bearer\s+(.+)$/i.exec(request.headers.authorization || '');
  if (!match) throw Object.assign(new Error('A valid session token is required.'), { status: 401 });
  let payload;
  try {
    ({ payload } = await jwtVerify(match[1], jwks, { issuer, audience }));
  } catch {
    throw Object.assign(new Error('Session token is invalid or expired.'), { status: 401 });
  }
  if (typeof payload.sub !== 'string' || !allowedSubjects.has(payload.sub)) {
    throw Object.assign(new Error('This user is not allowed to calculate routes.'), { status: 403 });
  }
  return payload.sub;
}

async function calculate(body, normalized) {
  const requestBody = {
    origin: { address: normalized.origin },
    destination: { address: normalized.destinationAddress },
    intermediates: normalized.stops.map((stop) => ({ location: { latLng: stop.address.latLng }, address: addressText(stop.address) })),
    travelMode: 'DRIVE',
    optimizeWaypointOrder: true,
    languageCode: 'pt-BR',
    units: 'METRIC'
  };
  for (const stop of requestBody.intermediates) {
    if (!stop.location.latLng) delete stop.location;
  }
  const upstream = await fetch('https://routes.googleapis.com/directions/v2:computeRoutes', {
    method: 'POST',
    headers: {
      'content-type': 'application/json',
      'X-Goog-Api-Key': googleApiKey,
      'X-Goog-FieldMask': 'routes.optimizedIntermediateWaypointIndex,routes.distanceMeters,routes.duration'
    },
    body: JSON.stringify(requestBody),
    signal: AbortSignal.timeout(20_000)
  });
  if (!upstream.ok) {
    const details = await upstream.text();
    console.error('Routes API error:', upstream.status, details.slice(0, 1000));
    throw Object.assign(new Error('Google Routes API could not calculate this route.'), { status: 502 });
  }
  const result = await upstream.json();
  const route = result.routes?.[0];
  if (!route) throw Object.assign(new Error('Google returned no route for these addresses.'), { status: 422 });
  const indices = route.optimizedIntermediateWaypointIndex ?? normalized.stops.map((_, index) => index);
  if (indices.length !== normalized.stops.length || new Set(indices).size !== indices.length || indices.some((index) => !Number.isInteger(index) || index < 0 || index >= normalized.stops.length)) {
    throw Object.assign(new Error('Google returned an invalid stop order.'), { status: 502 });
  }
  const orderedStopIds = indices.map((index) => normalized.stops[index].id);
  const destinationStopId = body.destination?.stopId ?? body.destination?.id;
  if (typeof destinationStopId === 'string' && destinationStopId) orderedStopIds.push(destinationStopId);
  return {
    revision: body.revision,
    orderedStopIds,
    distanceMeters: Number(route.distanceMeters || 0),
    durationSeconds: Math.ceil(Number.parseFloat(String(route.duration || '0s').replace(/s$/, '')))
  };
}

const app = createServer(async (request, response) => {
  if (request.method === 'GET' && request.url === '/health') return send(response, 200, { status: 'ok' });
  if (request.method !== 'POST' || request.url !== '/v1/routes/optimize') return send(response, 404, { message: 'Not found.' });
  try {
    const user = await authenticate(request);
    const body = await readJson(request);
    const normalized = validate(body);
    const attempt = request.headers['idempotency-key'];
    if (typeof attempt !== 'string' || attempt.length < 1 || attempt.length > 128) {
      return send(response, 400, { message: 'A valid Idempotency-Key is required.' });
    }
    const cached = attempts.get(`${user}:${attempt}`);
    if (cached) return send(response, 200, cached);
    if (calls >= maxCalls || (callsByUser.get(user) || 0) >= maxCallsPerUser) {
      return send(response, 429, { message: 'Route calculation limit reached.' });
    }
    calls += 1;
    callsByUser.set(user, (callsByUser.get(user) || 0) + 1);
    const result = await calculate(body, normalized);
    attempts.set(`${user}:${attempt}`, result);
    if (attempts.size > 1000) attempts.delete(attempts.keys().next().value);
    return send(response, 200, result);
  } catch (error) {
    return send(response, error.status || 500, { message: error.status ? error.message : 'Route calculation failed.' });
  }
});

app.listen(port, '0.0.0.0');
