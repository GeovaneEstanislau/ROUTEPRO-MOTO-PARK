# Arquitetura do RoutePro MotoPark

Este documento descreve a arquitetura real do projeto **RoutePro MotoPark**, refletindo o código‑fonte presente no repositório.

## Camadas Principais

1. **Camada de UI** (`app/src/main/java/com/contextual/navigation/ui/` e `motopark/ui/`)
   - Jetpack Compose / Views que exibem o mapa, listam estacionamentos e permitem interação do usuário.
2. **Camada de Apresentação / ViewModel** (`motopark/ui/MotoParkViewModel.kt`)
   - Orquestra chamadas ao repositório, expõe `StateFlow`/`LiveData` para a UI.
3. **Domínio** (`app/src/main/java/com/contextual/navigation/motopark/domain/`)
   - Modelos de negócio (`MotorcycleParkingPoint`, `ParkingContribution`, `ParkingImportMetadata`, etc.).
   - Regras de validação (`CoordinateValidator`, `VerificationPolicy`).
4. **Dados** (`app/src/main/java/com/contextual/navigation/motopark/data/`)
   - **Entidades Room** (`MotoParkEntities.kt`): `ParkingPointEntity`, `ParkingContributionEntity`, `ParkingImportMetadataEntity`, `DeliveryStopEntity`.
   - **DAO** (`MotoParkDao`): consultas, inserções (`upsertParkingPoint`, `upsertParkingPoints`), contadores, operações de deleção e desativação.
   - **Repositório** (`ParkingRepository.kt` → `RoomParkingRepository`):
     - Implementa a lógica de *upsert* de datasets importados (`upsertImportedDatasetPoints`).
     - Preserva campos comunitários (confirmações, reports) usando `mergePreservingCommunityFields`.
     - Conta inserções/atualizações/inalterados via variáveis `inserted`, `updated`, `unchanged`.
     - Exposição de fluxos (`observeAllParkingPoints`, `observeAllContributions`, `observeImportMetadata`).
5. **Importação CSV** (`motopark/importer/`)
   - `PbhMotofreteCsvParser.kt`: analisa o CSV bruto e devolve `ParseResult` com lista de `MotorcycleParkingPoint` e `ParkingImportMetadata`.
   - `ParkingCsvImporter.kt`: lê o asset CSV, delega ao parser e persiste via `RoomParkingRepository.upsertImportedDatasetPoints`. Retorna `ImportResult` com contadores reais.
6. **Workers & Serviços** (`motopark/importer/MotoParkSyncWorker.kt`, `logic/`)
   - Execução em background (WorkManager) para sincronização periódica.
7. **Navegação Externa** (`logic/ExternalNavigationLauncher.kt`)
   - Abre Google Maps ou Waze usando intents declaradas no `AndroidManifest.xml` (queries).

## Fluxo de Importação

1. **Leitura** – `ParkingCsvImporter.importCsv(context)` abre `assets/motopark/pbh_motofrete_20261103.csv`.
2. **Parse** – `PbhMotofreteCsvParser().parse(inputStream)` produz:
   - `points: List<MotorcycleParkingPoint>`
   - `metadata: ParkingImportMetadata`
   - Contadores de linhas, avisos, erros.
3. **Persistência** – `RoomParkingRepository.upsertImportedDatasetPoints(points, metadata, replaceDatasetId = null)`
   - Carrega todos os pontos atuais (`dao.getAllParkingPoints`).
   - Para cada ponto entrante:
     - Se inexistente → `inserted++` e persiste.
     - Se existente → `mergePreservingCommunityFields` (mantém `localConfirmationCount`, `localReportCount`, etc.).
       - Se houver mudanças oficiais relevantes → `updated++`.
       - Caso contrário → `unchanged++`.
   - Persistência em lote (`dao.upsertParkingPoints`).
   - Insere `metadata` via `dao.insertImportMetadata`.
4. **Resultado** – `ImportResult` contém `insertedOrUpdatedPoints = upsertResult.inserted + upsertResult.updated`.

## Decisões de Design & Trade‑offs

- **Room como fonte única de verdade** – garante consistência offline e simplifica observação via `Flow`.
- **Preservação de dados comunitários** – ao mesclar, campos de contribuição local nunca são sobrescritos por importações oficiais.
- **Sem @Transaction** – a operação de *upsert* não usa transação anotada; a atomicidade completa ainda não é garantida (há futuro ticket para envolver tudo em `@Transaction`).
- **Sincronização local‑only** – `ParkingCommunitySyncGateway` padrão é `LocalOnlyParkingCommunitySyncGateway`, permitindo evoluir para backend futuro sem impactar a API.
- **Separação clara de responsabilidades** – UI ⇄ ViewModel ⇄ Repositório ⇄ DAO ⇄ Entidades.

---
*Este documento será mantido sincronizado com o código‑fonte. Qualquer alteração em pacotes, entidades ou fluxos deve ser refletida aqui.*