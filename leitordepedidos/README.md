# Leitor de pedidos

Aplicativo Android para conferir endereços de notas, preparar um lote de entregas e abrir o percurso no Google Maps. A câmera, o leitor de texto e o cadastro funcionam localmente. O cálculo real usa um servidor Ktor.

## Instalar no Motorola

Transfira o arquivo Leitor-de-Pedidos-0.1.0-teste.apk para o aparelho e abra pelo aplicativo de arquivos. Se o Android solicitar, autorize a instalação para esse aplicativo e confirme. Abra **Leitor de pedidos** e autorize a câmera ao fotografar. Para conferir a ordem e os trechos sem acessar a API, selecione os pedidos e ative **Simular cálculo para teste** na tela Rota.

## Compilar e testar no Windows

Use JDK 21 e o SDK Android 35 com Build Tools 35.0.0. Configure ANDROID_HOME ou o sdk.dir no local.properties do projeto android.

```powershell
Set-Location android
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
.\gradlew.bat connectedDebugAndroidTest
Set-Location ..\server
.\gradlew.bat test
```

O APK de teste é produzido em android/app/build/outputs/apk/debug/app-debug.apk. A tarefa connectedDebugAndroidTest requer aparelho ou emulador autorizado. Use os casos de [validação física](specs/08-validacao.md) no Moto G75.

## Experimentar o fluxo

Adicione um pedido manual ou fotografe uma nota. Confira o endereço, selecione o pedido na lista e informe partida e fim. A opção de teste inverte a ordem das paradas intermediárias e omite estimativas. Use endereços fictícios nessa modalidade. Ela está disponível na compilação debug, que tem pacote separado da versão de distribuição.

## Configurar o cálculo real

Execute o servidor com JDK 21. Configure GOOGLE_ROUTES_API_KEY, OIDC_ISSUER, OIDC_JWKS_URL, OIDC_AUDIENCE, ROUTES_ALLOWED_SUBJECTS, ROUTES_MAX_CALLS e ROUTES_MAX_CALLS_PER_USER. A lista de usuários usa assuntos JWT separados por vírgula. Coloque um proxy HTTPS diante do servidor local e configure o endereço HTTPS e um JWT vigente em Configuração no aplicativo. O token fica em memória e deve ser informado de novo após o processo encerrar. Mantenha as cotas do Google configuradas, pois os limites em memória do servidor reiniciam junto com o processo.

Para testar o contrato localmente, defina ROUTES_SIMULATED=true e execute .\gradlew.bat run dentro de server. A simulação local fica vinculada a 127.0.0.1. Consulte o [contrato OpenAPI](contracts/openapi.yaml) e o [registro de implementação](specs/PROGRESSO.md).
