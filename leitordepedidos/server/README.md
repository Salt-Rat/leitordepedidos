# Servidor de rotas

API Node.js para o app Android. Recebe `POST /v1/routes/optimize`, valida JWT OIDC, limita chamadas em memória e chama Google Routes API. O token OIDC vai no cabeçalho `Authorization: Bearer ...`.

## Implantar no Google Cloud Run

1. No Google Cloud Console, crie um projeto, vincule faturamento e ative Cloud Run, Cloud Build, Artifact Registry e Routes API.
2. Crie uma chave da Google Routes API. Restrinja a chave à Routes API e guarde como segredo `GOOGLE_ROUTES_API_KEY`.
3. Configure um provedor OIDC. Cadastre issuer, URL JWKS e audience. Inclua o `sub` autorizado em `ROUTES_ALLOWED_SUBJECTS`.
4. Abra Cloud Shell, clone ou envie este projeto e execute:

   ```sh
   cd server
   gcloud run deploy leitor-de-pedidos \
     --source . \
     --region us-central1 \
     --allow-unauthenticated \
     --set-secrets GOOGLE_ROUTES_API_KEY=GOOGLE_ROUTES_API_KEY:latest \
     --set-env-vars OIDC_ISSUER='SEU_ISSUER',OIDC_JWKS_URL='SUA_URL_JWKS',OIDC_AUDIENCE='SUA_AUDIENCE',ROUTES_ALLOWED_SUBJECTS='SUB_DO_USUARIO',ROUTES_MAX_CALLS=100,ROUTES_MAX_CALLS_PER_USER=25
   ```

5. Copie a URL `https://...run.app` exibida pelo deploy. Teste `https://...run.app/health`.
6. No app, abra Configuração. Informe essa URL e um JWT vigente emitido pelo provedor OIDC para a audience configurada.

`--allow-unauthenticated` permite a conexão do celular à URL pública. A API ainda exige e valida o JWT em cada chamada.

## Variáveis

| Variável | Uso |
| --- | --- |
| `GOOGLE_ROUTES_API_KEY` | Segredo da Routes API. |
| `OIDC_ISSUER` | Emissor declarado pelo provedor OIDC. |
| `OIDC_JWKS_URL` | URL pública das chaves de verificação do provedor. |
| `OIDC_AUDIENCE` | Audience esperada no JWT. |
| `ROUTES_ALLOWED_SUBJECTS` | Um ou mais `sub`, separados por vírgula. |
| `ROUTES_MAX_CALLS` | Limite global por instância; padrão 100. |
| `ROUTES_MAX_CALLS_PER_USER` | Limite por usuário e instância; padrão 25. |

Os limites em memória reiniciam junto com as instâncias. Configure cotas na Routes API e alertas de orçamento no Google Cloud. Cloud Run oferece HTTPS automático.
