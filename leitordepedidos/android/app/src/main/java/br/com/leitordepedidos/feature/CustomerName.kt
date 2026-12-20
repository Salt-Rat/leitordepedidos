package br.com.leitordepedidos.feature

import br.com.leitordepedidos.domain.*

/** Enriches the original address parser without changing its address rules. */
object LocalReceiptReader {
    const val CITY = "Diamantina"
    const val STATE = "MG"

    fun parse(text: String): Reading {
        val reading = ReceiptParser.parse(text)
        val customer = CustomerName.extract(text)
        val name = reading.address.cliente.ifBlank { customer.name }
        return reading.copy(
            address = reading.address.copy(cidade = CITY, uf = STATE, cliente = name),
            alerts = reading.alerts.filterNot { it == "UF_AUSENTE" } + when {
                name.isBlank() -> listOf("CLIENTE_AUSENTE")
                reading.address.cliente.isBlank() && !customer.labelled -> listOf("CONFERIR_CLIENTE")
                else -> emptyList()
            }
        )
    }
}

object CustomerName {
    data class Result(val name: String = "", val labelled: Boolean = false)
    private val label = Regex("""(?i)^(?:nome(?:\s+do\s+cliente)?|cliente|consumidor|destinat[aá]rio)\s*(?:[:|=-]\s*|\s+|$)(.*)$""")
    private val address = Regex("""^(?:endere[cç]o|entregar em|entrega\s*:|rua\b|r\.|avenida\b|av\.|travessa\b|beco\b|bairro\b|cidade\b|cep\b)""")
    private val metadata = Regex("""\b(?:pedido|comanda|mesa|senha|data|hora|telefone|celular|whatsapp|cnpj|cpf|ie|operador|atendente|caixa|subtotal|total|pagamento|pix|dinheiro|cartao|delivery|entrega|retirada|previsao|observacao|itens|quantidade|produto|codigo|cupom|fiscal|consumidor|cliente|nome|valor|troco)\b""")
    private val business = Regex("""\b(?:restaurante|restaurantes|lanchonete|pizzaria|hamburgueria|padaria|pastelaria|sorveteria|acaiteria|mercearia|mercado|bar|lanches|pizzas|pizza|burger|burguer|sushi|acai|food|foods|ltda|eireli)\b""")
    private val boundary = Regex("""^(?:itens(?: do pedido)?|produtos|qtd\b|quantidade\b|pagamento|formas de pagamento|subtotal|total)""")

    fun extract(text: String): Result {
        val lines = text.lines().map { it.replace(Regex("\\s+"), " ").trim() }.filter(String::isNotBlank)
        val header = lines.take(30).takeWhile { !boundary.containsMatchIn(normalized(it)) }
        for ((index, line) in header.withIndex()) {
            val match = label.matchEntire(line) ?: continue
            val value = match.groupValues[1].ifBlank { header.getOrNull(index + 1).orEmpty() }
            val name = clean(value)
            if (plausible(name)) return Result(name, true)
        }
        // A name without a label is only proposed near the beginning of the delivery block.
        // Review explicitly asks the user to check it: merchant headings can also look like names.
        val startOfAddress = header.indexOfFirst { address.containsMatchIn(normalized(it)) }
        if (startOfAddress < 1) return Result()
        val candidate = header.take(startOfAddress).takeLast(4).asReversed()
            .firstOrNull { !metadata.containsMatchIn(normalized(it)) && plausible(clean(it)) }
        return Result(candidate?.let(::clean).orEmpty())
    }

    private fun clean(value: String): String = value
        .replace(Regex("""\s*\|.*$"""), "")
        .replace(Regex("""(?i)\s+(?:[-–]\s*)?(?:telefone|tel\.?|celular|cel\.?|whatsapp|cpf|pedido|comanda)\s*[:=#]\s*.*$"""), "")
        .replace(Regex("""\s*[-–(]?\s*(?:\+?55\s*)?\(?\d{2}\)?\s*\d{4,5}[- ]?\d{4}.*$"""), "")
        .replace(Regex("""^\s*\d+\s*[-–:]\s*"""), "")
        .trim(' ', '-', '–', ':', '|')

    private fun plausible(value: String): Boolean {
        val normalized = normalized(value)
        return value.length in 2..90 && value.count(Char::isLetter) >= 2 &&
            value.all { it.isLetter() || it in " .'-’" } &&
            !address.containsMatchIn(normalized) && !metadata.containsMatchIn(normalized) &&
            !business.containsMatchIn(normalized) && normalized !in setOf("diamantina", "minas gerais", "mg", "brasil")
    }
}
