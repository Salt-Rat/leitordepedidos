package br.com.leitordepedidos
import br.com.leitordepedidos.domain.DomainChecks
import br.com.leitordepedidos.domain.ReceiptParser
import org.junit.Assert.*
import org.junit.Test

class DomainTest {
    @Test fun ambiguityAndStreetNumbers() {
        assertEquals(2, ReceiptParser.parse("Rua Alfa, 12\nRua Beta, 18").choices.size)
        assertEquals("", ReceiptParser.parse("Rua 25 de Março\nCEP 01000-000").address.numero)
        assertEquals("21", ReceiptParser.parse("Loja Rua A, 10\nEntrega Rua B, 21").address.numero)
    }
    @Test fun routesAndMaps() = DomainChecks.routes()
}
