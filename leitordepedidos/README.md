# Leitor de pedidos

Aplicativo Android para ler comandas, conferir o cliente e o endereço, separar pedidos em grupos de rota e abrir o percurso no Google Maps.

## Instalar a versão 0.1.1

Abra `Leitor-de-Pedidos-0.1.1-teste.apk` no celular e confirme a atualização. O pacote de teste e a chave de assinatura são os mesmos da versão 0.1.0. Instale por cima da versão anterior, sem desinstalar, para manter os pedidos.

## Fotografar e revisar

Cidade e estado ficam fixos em Diamantina, MG. O leitor procura o cliente nos campos Nome/Cliente/Consumidor/Destinatário e também próximo ao início do endereço. Nomes sem rótulo recebem um aviso para conferência. Se não conseguir identificar o cliente, o app avisa e permite preencher o campo manualmente. O nome é salvo com o pedido e aparece na lista e na busca.

A leitura de ruas e quebras de linha mantém as regras anteriores. A foto não é armazenada no cadastro.

## Separar rotas

1. Marque os pedidos desejados ou use **Selecionar todos exibidos**.
2. Digite o nome do grupo, por exemplo `Centro`, e toque em **Salvar selecionados neste grupo**.
3. Filtre o grupo e use **Selecionar pendentes exibidos**.
4. Toque em **Criar rota com selecionados**. Somente esses pedidos entram na rota.
5. Informe partida e destino, toque em **Gerar rota** e depois **Abrir no Google Maps**.

O modo padrão funciona sem servidor ou chave de API. Mantém a ordem dos pedidos e o Google Maps calcula os caminhos, distância e duração ao abrir. Não otimiza automaticamente a sequência de entregas. Lotes longos são abertos por trechos, com até três paradas intermediárias por link. Também existe navegação de uma parada por vez. O limite atual do lote é de 25 paradas intermediárias.

A opção **Otimizar sequência pela API configurada** é opcional e exige o [servidor de rotas](server/README.md).

## Excluir pedidos

**Excluir selecionados** remove somente os pedidos marcados. **Excluir todos os pedidos** inclui todos os grupos, rascunhos e entregues, mesmo com filtro ativo. Ambos mostram a quantidade e exigem confirmação em um segundo diálogo. Cancelar não altera os dados. Excluir pedidos da rota atual invalida o percurso para que seja recalculado.

## Compilar e testar

Use JDK 21, SDK Android 35 e Build Tools 35.0.0. Configure `sdk.dir` em `android/local.properties` ou `ANDROID_HOME`.

```sh
cd android
bash gradlew testDebugUnitTest assembleDebug
```

Os testes unitários cobrem leitura de nomes, revisão e regras de rotas. Os testes de integração usam Robolectric com Room/SQLite real em ambiente simulado para conferir persistência, seleção de grupos, exclusão e migração do banco. Não substituem a conferência da câmera e navegação no celular.

O APK é gerado em `android/app/build/outputs/apk/debug/app-debug.apk`. A chave de atualização local está em `build/android-user/debug.keystore`; sem ela não é possível substituir o APK anterior preservando a instalação.

Os fontes do módulo compartilhado não estavam nesta cópia. Foi recuperado o módulo compilado existente, conforme [registro de recuperação](android/app/libs/README.md).
