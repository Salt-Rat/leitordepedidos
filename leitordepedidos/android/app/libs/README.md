# Módulo recuperado

`receipt-domain-legacy.jar` contém as classes e metadados Kotlin recuperados de
`build/domain`, que já existiam junto ao APK 0.1.0 neste projeto. Os fontes em
`shared/src/main/kotlin` não vieram nesta cópia e não estavam no histórico Git.
O JAR preserva o parser de endereços e as regras de rotas existentes. Não contém
`DomainChecks`, separado em `../test-libs/domain-checks-legacy.jar` para os testes.

A extração adicional de cliente e a localização fixa estão em
`feature/CustomerName.kt`. Caso os fontes originais sejam recuperados, remova
a dependência deste JAR antes de reativá-los, para evitar classes duplicadas.

Os testes antigos de recibos dependiam de dois arquivos JSON também ausentes.
Os testes atuais usam recibos sintéticos explícitos; fotos reais ainda precisam
ser conferidas no aparelho.
