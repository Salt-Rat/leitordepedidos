package br.com.leitordepedidos
import br.com.leitordepedidos.domain.DomainChecks
import org.junit.Test

class DomainTest {
    @Test fun fixturesAndAmbiguity() = DomainChecks.receipts()
    @Test fun routesAndMaps() = DomainChecks.routes()
}
