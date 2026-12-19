package br.com.leitordepedidos.data

import br.com.leitordepedidos.domain.*
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URI

interface RouteGateway {
    suspend fun calculate(request: RouteRequest, attempt: String): RouteResult
}

class RemoteRoutes(private val server: String, private val token: String) : RouteGateway {
    override suspend fun calculate(request: RouteRequest, attempt: String): RouteResult = withContext(Dispatchers.IO) {
        val base = URI(server.trim())
        require(base.scheme == "https" && base.host != null && base.userInfo == null &&
            base.query == null && base.fragment == null && token.isNotBlank()) {
            "Configure o endereço HTTPS do servidor e o token de sessão."
        }
        val url = URI(server.trim().trimEnd('/') + "/v1/routes/optimize").toURL()
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 6000
            conn.readTimeout = 14000
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer ${token.trim()}")
            conn.setRequestProperty("Idempotency-Key", attempt)
            val body = Gson().toJson(request).toByteArray(Charsets.UTF_8)
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use { it.write(body) }
            if (conn.responseCode != 200) {
                val message = conn.errorStream?.bufferedReader()?.use { reader ->
                    runCatching { JsonParser.parseReader(reader).asJsonObject.get("message")?.asString }.getOrNull()
                }
                error(message ?: "Não foi possível calcular a rota.")
            }
            conn.inputStream.bufferedReader().use {
                Gson().fromJson(it, RouteResult::class.java).also { result ->
                    check(result.matches(request)) { "Resposta inválida. Nenhum trajeto foi atualizado." }
                }
            }
        } finally { conn.disconnect() }
    }
}
