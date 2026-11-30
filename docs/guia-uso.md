# Guia de Uso – RoutePro MotoPark

## Pré‑requisitos reais

- **JDK 21** instalado e a variável de ambiente `JAVA_HOME` apontando para o diretório JDK.
- **Android SDK** (API 33) instalado. Se estiver usando Android Studio, o SDK já está configurado.
- **Gradle Wrapper** incluído no projeto (`gradlew` / `gradlew.bat`). Não é necessário ter o Gradle instalado globalmente.
- **Android Studio Flamingo (2022.2.1) ou superior** para desenvolvimento UI, debug e emuladores.
- **Dispositivo ou emulador Android** com API 33 ou superior para executar o app.

## Build e testes (linha de comando)

```bash
# Instalar dependências e compilar o APK de debug
./gradlew.bat assembleDebug

# Instalar o APK no dispositivo/emulador conectado
./gradlew.bat installDebug
```

### Executar testes unitários (incluindo o módulo MotoPark)

```bash
# Executa todos os testes de unidade
./gradlew.bat testDebugUnitTest

# Executa apenas os testes relativos ao MotoPark
./gradlew.bat testDebugUnitTest --tests "com.contextual.navigation.motopark.*"
```

## Importação de dataset CSV

O fluxo real de importação utiliza duas classes principais:

1. **`PbhMotofreteCsvParser`** – Analisa o CSV (`assets/motopark/pbh_motofrete_20261103.csv`).
   - Retorna `CsvImportParseResult` contendo a lista de `MotorcycleParkingPoint` e um objeto `ParkingImportMetadata`.
2. **`ParkingCsvImporter`** – Faz a importação efetiva.
   - Chama `PbhMotofreteCsvParser().parse(inputStream)`.
   - Obtém a instância do banco via `AppDatabase.getInstance(context)` e cria `RoomParkingRepository`.
   - Persiste os pontos e o metadata usando `RoomParkingRepository.upsertImportedDatasetPoints(points, metadata, replaceDatasetId = null)`.
   - O método devolve `ImportResult` com contadores reais (linhas válidas, linhas inseridas/atualizadas, avisos, erros).

### Parâmetro `replaceDatasetId`

- **`null` (padrão)** – O importador *não* remove registros que deixaram de aparecer no CSV; apenas insere ou atualiza pontos existentes.
- **Valor não‑nulo** – Quando implementado, indica que o dataset deve substituir completamente um dataset anterior identificado por `replaceDatasetId`. Nesse caso a camada de repositório removeria pontos que não estejam presentes no novo conjunto (a lógica ainda está reservada para futuras versões).

## Como usar a importação na prática

```kotlin
// Exemplo dentro de uma coroutine (e.g. em um ViewModel)
viewModelScope.launch {
    try {
        val result = ParkingCsvImporter.importCsv(appContext)
        // Exibir resultado ao usuário
        Log.i("Import", "Inserted/updated: ${result.insertedOrUpdatedPoints}, warnings: ${result.warnings.size}")
    } catch (e: Exception) {
        Log.e("Import", "Failed: ${e.message}")
    }
}
```

*O `ImportResult` contém*: `totalRows`, `validRows`, `skippedInvalidRows`, `duplicateRulesMerged`, `insertedOrUpdatedPoints`, `warnings` e `error` (se houver).

---
*Este guia será mantido sincronizado com o código. Qualquer mudança nos requisitos de ambiente, nos comandos de build ou na API de importação deve ser refletida aqui.*