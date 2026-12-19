# Planejador de rotas de entrega por foto para Android

**Guia de implementação** — [Especificações para o GPT Sol](specs/README.md). O projeto está em planejamento. As metas ainda precisam ser medidas no aparelho.

## Plataforma e desempenho

O alvo é o **Motorola Moto G75 5G**. A [configuração brasileira consultada](https://empresas.motorola.com.br/smartphone-moto-g75-5g/p) tem Snapdragon 6 Gen 3, 8 GB de RAM física e Android 14 de fábrica. O hardware é adequado em princípio para processar um pedido por vez. Confirmar o desempenho com o [protocolo de validação](specs/08-validacao.md).

Recomenda-se Kotlin nativo com Jetpack Compose no Android e Kotlin com Ktor no servidor. O celular reconhece o texto localmente, libera a imagem depois da revisão e salva os campos em Room. O servidor protege a chave e solicita a otimização ao Google. O Maps cuida da navegação. A câmera não precisa analisar vídeo continuamente.

O entregador fotografa os pedidos no Motorola, confere os endereços e gera uma sequência de entregas para abrir no Google Maps. O objetivo é reduzir o tempo estimado de deslocamento. A primeira versão será distribuída como APK para instalação direta no aparelho.

A captura, a leitura, a edição e o armazenamento devem funcionar sem internet. A otimização proposta requer conexão. Sem rede, o aplicativo mantém os pedidos salvos e permite tentar novamente depois.

## Fluxo da primeira versão

1. Tocar em **Tirar foto** e enquadrar o pedido.
2. Conferir a imagem e repetir a foto se o texto estiver desfocado.
3. Extrair o texto por reconhecimento óptico de caracteres (OCR) e localizar o endereço de entrega.
4. Revisar e editar os campos. Se algum dado estiver ausente ou ambíguo, destacar o campo para preenchimento manual.
5. Tocar em **Salvar pedido** para gravar os dados confirmados no celular.
6. Tocar em **Fotografar próximo** até terminar o lote. Na lista, selecionar os pedidos que sairão juntos.
7. Confirmar cidade, UF, veículo e partida. Escolher retorno à loja, outra localização ou uma entrega como destino final.
8. Tocar em **Gerar rota** para ver as paradas numeradas, a distância total e o tempo estimado de deslocamento.
9. Conferir a sequência e tocar em **Abrir no Google Maps** para iniciar a navegação.

## Edição de ruas e pedidos salvos

- Em **Pedidos → Editar**, permitir corrigir rua, número, bairro, cidade, UF e complemento a qualquer momento antes ou depois de gerar a rota.
- Em **Ruas salvas**, permitir corrigir o nome de uma rua para reutilização em novos pedidos. Identificar a rua também por bairro, cidade e UF para distinguir nomes iguais.
- Por padrão, a edição de um pedido afeta apenas aquele pedido. Ao corrigir o cadastro de uma rua, mostrar os pedidos pendentes vinculados e permitir escolher quais atualizar. Preservar os pedidos concluídos.
- Se uma parada mudar, sinalizar que a rota está desatualizada e solicitar novo cálculo antes de reabrir o Maps. Se a entrega já começou, recalcular a partir da posição informada pelo entregador, considerando apenas as paradas restantes.
- As alterações ficam no aplicativo. A primeira versão não inclui editor de mapa nem envia correções ao cadastro público do Google Maps.

## Cálculo e navegação

1. **Validar os destinos.** Destacar endereços incompletos ou ambíguos para revisão. Se dois pedidos tiverem o mesmo endereço, oferecer uma única parada mantendo os dois pedidos identificados.
2. **Ordenar as entregas.** A proposta é usar [Compute Routes da Google Routes API](https://developers.google.com/maps/documentation/routes/opt-way) com `optimizeWaypointOrder=true`. A origem e o destino ficam fixos. A API reorganiza as paradas intermediárias priorizando tempo de viagem e considerando distância e conversões. Se houver retorno à loja, usar a loja como origem e destino e inserir todas as entregas como paradas intermediárias.
3. **Conferir o resultado.** Associar a ordem devolvida aos identificadores dos pedidos. Verificar se todas as entregas selecionadas estão representadas antes de liberar a navegação.
4. **Abrir o trajeto.** Os [links do Google Maps](https://developers.google.com/maps/documentation/urls/get-started) preservam a ordem enviada nos ambientes compatíveis. São aceitas até três paradas intermediárias no navegador móvel e até nove nos demais ambientes compatíveis. Se o trajeto exceder o limite do link, dividir a sequência já calculada em trechos e usar o fim de cada trecho como início do próximo. Oferecer navegação parada a parada como alternativa.

O [limite de cálculo](https://developers.google.com/maps/documentation/routes/intermed_waypoints) é de 25 intermediárias por solicitação. Acima dele, dividir os pedidos em lotes antes do cálculo. Já a divisão em trechos para abrir o Maps ocorre depois do cálculo e mantém a ordem definida.

Antes de ativar a API, avaliar custos e limites para o volume esperado, configurar cotas e manter a chave no servidor. Enviar ao serviço de rotas apenas os locais necessários, sem fotos, nomes de clientes ou telefones.

## Exemplo de leitura

Pedido fictício fotografado

```text
          PEDIDO Nº 1548
Cliente: João da Silva
Telefone: (11) 99999-9999

Endereço: Rua das Flores, 125
Bairro: Jardim Primavera
Complemento: Casa azul

Total: R$ 45,90
```

Tela de conferência

| Campo editável | Valor esperado |
| --- | --- |
| Rua | Rua das Flores |
| Número | 125 |
| Bairro | Jardim Primavera |
| Cliente (opcional) | João da Silva |
| Complemento (opcional) | Casa azul |

O aplicativo deve distinguir o número da casa do número do pedido, do telefone e do valor da compra. Se o cupom trouxer dois endereços, deve priorizar o identificado como destino da entrega e pedir confirmação em caso de dúvida.

## Tecnologias propostas

| Componente | Função |
| --- | --- |
| Kotlin e Android Studio | Desenvolver o aplicativo e gerar o APK |
| CameraX | Capturar a foto com a câmera do Motorola |
| [Google ML Kit Text Recognition](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) | Ler texto em alfabeto latino com o modelo incorporado ao APK, sem cobrança por foto nem download no primeiro uso |
| Regras de extração em Kotlin | Separar os campos usando rótulos, linhas e padrões observados nos pedidos |
| Room e SQLite | Guardar os pedidos confirmados no aparelho |
| Serviço próprio e Google Routes API | Calcular a sequência e devolver distância e duração estimadas |
| Google Maps | Navegar pelas paradas na ordem calculada |

## Etapas de desenvolvimento

- [x] Definir o modelo alvo como Moto G75 5G.
- [ ] Confirmar a versão instalada do Android no aparelho de teste.
- [x] Identificar três formatos em quatro fotos e documentar [regras e testes sintéticos](specs/03a-modelos.md). As imagens originais ficam fora do projeto.
- [x] Revisar mais 40 fotos e documentar [quarto formato, falhas potenciais e soluções](specs/03b-segundo-lote.md).
- [x] Executar os 13 casos sintéticos de extração no JVM.
- [ ] Validar no G75 a captura de notas giradas, lado a lado e com reflexos.
- [ ] Testar o OCR nas amostras antes de definir as regras de extração. Se houver manuscritos, avaliar a precisão separadamente.
- [ ] Implementar a câmera, a leitura e o formulário de conferência.
- [ ] Implementar captura em sequência, lista de pedidos e edição local de ruas e endereços.
- [ ] Implementar seleção de pedidos, origem, destino e cálculo da rota pelo servidor.
- [ ] Exibir a sequência, permitir marcar entregas concluídas e recalcular as restantes.
- [ ] Testar a abertura no Maps em um ou mais trechos.
- [ ] Gerar o APK, instalar no Motorola e executar os testes de aceitação.

## Testes de aceitação

| Cenário | Resultado esperado |
| --- | --- |
| Primeira abertura em modo avião após instalar o APK | É possível fotografar, ler, revisar e salvar um pedido. |
| Pedido do exemplo | O número da casa é 125 e a rua e o bairro correspondem à foto. |
| Bairro ausente ou número ilegível | O campo fica sinalizado para revisão, sem inventar valores. |
| Correção manual seguida de reinício do aplicativo | A lista exibe os dados corrigidos e salvos. |
| Rota com retorno à loja | A sequência começa e termina na loja e inclui todas as entregas selecionadas. |
| Rua corrigida após gerar a rota | O aplicativo pede novo cálculo e usa a correção ao reabrir o Maps. |
| Rua compartilhada por vários pedidos | Apenas os pedidos escolhidos recebem a correção. |
| Trajeto maior que o limite do link | Os trechos preservam a sequência sem perder entregas. |
| Falha de conexão ao gerar a rota | Os pedidos ficam salvos para nova tentativa. |

## Melhorias futuras

- Detectar fotos repetidas do mesmo pedido.
- Sugerir lotes de entrega por bairro.
- Oferecer navegação pelo Waze.
- Consultar o histórico diário de entregas.

## Questões em aberto

1. Qual versão do Android está instalada no Moto G75?
2. Os pedidos são impressos em papel térmico, escritos à mão ou de ambos os tipos?
3. Os estabelecimentos usam o mesmo formato de pedido? Há uma foto de exemplo de cada formato?
4. Quantos pedidos costumam sair juntos e qual é o maior lote esperado?
5. O entregador volta à loja, escolhe o destino final ou precisa que o aplicativo escolha a última entrega livremente? Essa última opção exige uma estratégia adicional, pois o cálculo proposto fixa o destino.
6. As entregas são feitas de moto, carro ou outro veículo?
