package br.com.leitordepedidos

import br.com.leitordepedidos.feature.CustomerName
import br.com.leitordepedidos.feature.LocalReceiptReader
import br.com.leitordepedidos.domain.Address
import org.junit.Assert.*
import org.junit.Test

class CustomerNameTest {
    @Test fun rereadingFillsMissingNameAndKeepsManualCorrections() {
        val original = Address(cliente = "")
        assertEquals("Ana Paula", preserveReview(original, original, Address(cliente = "Ana Paula")).cliente)
        assertEquals("Ana Paula", preserveReview(original, null, Address(cliente = "Ana Paula")).cliente)
        assertEquals("Maria José", preserveReview(Address(cliente = "Maria José"), original, Address(cliente = "Ana Paula")).cliente)
        assertEquals("Ana Paula", preserveReview(Address(cliente = "Ana Paula"), Address(cliente = "Ana Paula"), Address()).cliente)
    }
    @Test fun labelledNamesAndPhoneNumbers() {
        listOf(
            "Cliente: Ana Paula" to "Ana Paula",
            "Cliente: Estela Marcelina" to "Estela Marcelina",
            "Nome do cliente: João D'Ávila" to "João D'Ávila",
            "CLIENTE\nMaria José" to "Maria José",
            "Cliente: 123 - Ana Paula" to "Ana Paula",
            "Cliente: Ana Paula (38) 99999-1234" to "Ana Paula",
            "Nome: Ana Paula | Telefone: 38999991234" to "Ana Paula"
        ).forEach { (text, expected) ->
            val result = CustomerName.extract("Pizzaria Teste\nPedido 123\n$text\nEndereço: Rua A, 10")
            assertEquals(text, expected, result.name)
            assertTrue(result.labelled)
        }
    }

    @Test fun unlabelledHeaderNameNeedsReview() {
        val reading = LocalReceiptReader.parse("Pedido 123\nMaria José\nEndereço: Rua A, 10\nBairro: Centro")
        assertEquals("Maria José", reading.address.cliente)
        assertTrue("CONFERIR_CLIENTE" in reading.alerts)
        assertEquals("Diamantina", reading.address.cidade)
        assertEquals("MG", reading.address.uf)
    }

    @Test fun doesNotTreatProductsNumbersOrMerchantAsCustomer() {
        listOf(
            "Pizzaria Teste\nPedido 123\nEndereço: Rua A, 10",
            "Cliente:\nTelefone: 38999991234\nEndereço: Rua A, 10",
            "Pedido 123\nEndereço: Rua A, 10\nItens do pedido\nNome: Pizza Grande",
            "Cliente: 12345\nEndereço: Rua A, 10"
        ).forEach { assertEquals(it, "", CustomerName.extract(it).name) }
    }

    @Test fun namesRemainOptionalAndMissingNamesAreVisible() {
        val reading = LocalReceiptReader.parse("Endereço: Rua A, 10\nBairro: Centro")
        assertTrue("CLIENTE_AUSENTE" in reading.alerts)
        assertFalse("UF_AUSENTE" in reading.alerts)
    }
}
