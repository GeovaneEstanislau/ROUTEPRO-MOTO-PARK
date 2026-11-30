# Guia de Uso — RoutePro MotoPark

Este guia reúne os pré-requisitos reais do projeto, comandos de build e testes, o fluxo real de importação de CSV e dicas práticas de solução de problemas no ambiente de desenvolvimento em Windows/Linux.

## Pré-requisitos Reais

- **JDK 21** instalado (utilize a variável `JAVA_HOME` apontando para o JDK 21).
- **Android SDK** com:
  - `compileSdk = 35`
  - `targetSdk = 34`
  - `minSdk = 24`
- **Gradle Wrapper 9.3.1** incluído no repositório (`gradlew.bat` no Windows e `./gradlew` no Linux/macOS).
- **Android Studio** atualizado (compatível com Android Gradle Plugin `9.1.0` e Kotlin `2.2.10`).
- **Dispositivo físico ou emulador Android** (API 24+, recomendado API 34) com Depuração USB ativada para instalação via `adb`.

## Build e Execução via Linha de Comando

### Windows (PowerShell)

```powershell
Set-Location "C:\Users\Geovane\Desktop\Baixando\RoutePro"
$env:JAVA_HOME = 'C:\Users\Geovane\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2'

# Compilar o APK de debug (saída em app\build\outputs\apk\debug\app-debug.apk)
.\gradlew.bat assembleDebug

# Instalar no dispositivo ou emulador conectado
.\gradlew.bat installDebug
```

### Linux / macOS

```bash
chmod +x ./gradlew
./gradlew assembleDebug
./gradlew installDebug
```

## Execução dos Testes Unitários

```powershell
# Executar toda a suíte unitária debug
.\gradlew.bat testDebugUnitTest

# Executar apenas os testes do módulo MotoPark
.\gradlew.bat testDebugUnitTest --tests "com.contextual.navigation.motopark.*"

# Gerar build e rodar testes juntos (mesma sequência do GitHub Actions)
.\gradlew.bat testDebugUnitTest assembleDebug
```

Os relatórios XML de teste são gravados em `app/build/test-results/testDebugUnitTest/`. No pipeline de CI (`.github/workflows/android-ci.yml`), eles também são publicados como artefato `test-results`.

## Fluxo de Importação e Atualização de CSV

### 1. Asset embarcado (`ParkingCsvImporter`)

Na inicialização da `MainActivity`, caso `getLatestImportMetadata()` retorne `null`, `MainActivity.maybeRunInitialImport()` dispara `ParkingCsvImporter.importCsv(context)` em `Dispatchers.IO`:

1. Abre `app/src/main/assets/motopark/pbh_motofrete_20261103.csv`.
2. Analisa os registros com `PbhMotofreteCsvParser().parse(inputStream)`, convertendo coordenadas UTM (`EPSG:31983`) para `WGS84` e agrupando múltiplas regras de dia/horário que apontam para o mesmo ponto físico.
3. Persiste via `RoomParkingRepository.upsertImportedDatasetPoints(points, metadata, replaceDatasetId = null)`.
4. Retorna `ImportResult` com `totalRows`, `validRows`, `skippedInvalidRows`, `duplicateRulesMerged`, `insertedOrUpdatedPoints` (`upsertResult.inserted + upsertResult.updated`), `warnings` e `error`.

### 2. Sincronização com o Portal da PBH e CSV manual (`PbhOpenDataService`)

- `PbhOpenDataService.ensureBundledSeedImported()` importa o snapshot embarcado caso não existam pontos oficiais salvos.
- `PbhOpenDataService.syncFromPbhPortal(forceRefresh)` consulta a API CKAN (`https://dados.pbh.gov.br/api/3/action/package_show?id=estacionamento-publico-motofrete`), respeitando intervalo mínimo de 24 horas entre checagens automáticas e verificando hash do recurso antes de reimportar.
- `PbhOpenDataService.importManualCsvUri(uri, displayName)` permite importar arquivos CSV locais selecionados pelo usuário (`OriginType.MANUAL_IMPORT`).

### 3. Comportamento real do parâmetro `replaceDatasetId`

Em `RoomParkingRepository.upsertImportedDatasetPoints`:
- **`replaceDatasetId = null` (ou em branco)**: utilizado por `ParkingCsvImporter.importCsv` e por importações manuais. Apenas insere novos pontos e atualiza os alterados, preservando integralmente pontos oficiais antigos que tenham sido omitidos no CSV e mantendo todas as contribuições comunitárias.
- **`replaceDatasetId` não nulo e não vazio** (como `PbhMotofreteCsvParser.DATASET_ID_PBH_MOTOFRETE` usado em `PbhOpenDataService`): após atualizar/inserir os pontos recebidos e quando `points` não está vazio, executa `dao.deleteRemovedDatasetPoints(sourceType, datasetId, retainedIds)` para remover apenas registros daquele `sourceType` e `datasetId` que deixaram de constar na lista importada, preservando pontos comunitários (`ParkingSourceType.COMMUNITY`) e de outros datasets.

## Solução de Problemas Práticos

- **Erro de versão de Java no Gradle**: garanta que `JAVA_HOME` aponte para o **JDK 21** antes de invocar `gradlew.bat` (o arquivo `gradle.properties` possui `# org.gradle.java.home=...` comentado para permitir flexibilidade por máquina).
- **`adb` não reconhecido no PowerShell**: adicione `platform-tools` do Android SDK ao `PATH` da sessão ou utilize o terminal integrado do Android Studio.
- **Voz (TTS / reconhecimento) sem áudio ou indisponível**: verifique nas configurações do aparelho Android se o pacote de voz em **Português (Brasil)** (`pt-BR`) está baixado no mecanismo de conversão de texto em fala do Google.
- **Mapa sem tiles em testes offline**: apenas tiles previamente visualizados permanecem no cache em disco (limite de 64 MB configurado em `MotoParkMapProviders.configureOsmdroid`); os pontos do MotoPark continuam disponíveis localmente via Room.
