# Arquitetura do RoutePro MotoPark

Este documento descreve a arquitetura real do **RoutePro MotoPark**, refletindo diretamente os arquivos e contratos implementados em `app/src/main/`.

## Estrutura de Pacotes (`com.contextual.navigation`)

1. **`ui/` e `motopark/ui/` (Apresentação e Estado)**
   - `MainActivity.kt`: inicializa `AppDatabase`, motor de navegação (`NavigationEngine`), IA (`NavigationAI`), alertas por voz (`VoiceAlertManager`), controlador de voz (`VoiceController`), telemetria e importação inicial assíncrona (`ParkingCsvImporter.importCsv`).
   - `ui/NavigationUI.kt` e `ui/MainViewModel.kt`: interface Jetpack Compose com mapa `osmdroid`, barra de busca, velocímetro, banner de alertas, botão SOS e prévia de câmera.
   - `motopark/ui/MotoParkMap.kt`: wrapper Compose sobre `MapView` (`osmdroid`) com marcadores por status, ponto de entrega ativa, marcador GPS e escolha de coordenada no mapa.
   - `motopark/ui/MotoParkBadgesAndStates.kt`: badges semânticos (`ParkingStatusBadge`, `ParkingSourceBadge`, `FieldVerificationBadge`) e banners/estados (`LocationPermissionState`, `OfflineStaleBanner`, `RiderSafetyNotice`, `ParkingLoadingState`, `ParkingErrorState`, `EmptyParkingState`).
   - `motopark/ui/MotoParkUiState.kt` e `motopark/ui/MotoParkViewModel.kt`: expõe `StateFlow<MotoParkUiState>`, aplica filtros por proximidade e coordena ações comunitárias locais e sincronização com a PBH.

2. **`motopark/domain/` e `delivery/` (Domínio)**
   - `ParkingModels.kt`: define `MotorcycleParkingPoint`, `ParkingContribution`, `ParkingImportMetadata`, `CityViewportConfig` (padrão `BELO_HORIZONTE`, além de Contagem, Betim e São Paulo), `ParkingFilterState` e enums de tipo, origem e status.
   - `ParkingDomainRules.kt`: validação de coordenadas WGS84 e limites do Brasil (`CoordinateValidator`), distância Haversine com formatação métrica em `pt-BR` (`GeoDistanceCalculator`), motor de filtragem e ordenação (`ParkingFilterEngine`) e transições de status (`VerificationPolicy`).
   - `delivery/DeliveryModels.kt` e `delivery/DeliveryRepository.kt`: fila local de entregas (`DeliveryStop`) e ponte modular (`DeliveryParkingBridge`) para localizar vagas próximas a uma entrega ou ao longo de waypoints.

3. **`data/` e `motopark/data/` (Persistência Local com Room)**
   - `data/DataLayer.kt`: define `AppDatabase` (`version = 7`, arquivo `navigation_orvio.db`, com `MIGRATION_6_7`) reunindo `NavigationDao`, `MotoParkDao` e `DeliveryDao`.
   - `motopark/data/MotoParkEntities.kt`:
     - Tabelas Room: `parking_points` (`ParkingPointEntity`), `parking_contributions` (`ParkingContributionEntity`), `parking_import_metadata` (`ParkingImportMetadataEntity`) e `deliveries` (`DeliveryStopEntity`).
     - DAO `MotoParkDao`: consultas reativas (`Flow`), busca por bounding box, inserção/atualização em lote (`upsertParkingPoints`), desativação (`disableParkingPoint`), remoção condicional (`deleteRemovedDatasetPoints`) e registro de metadados (`insertImportMetadata`).
   - `motopark/data/ParkingRepository.kt` (`RoomParkingRepository`):
     - `upsertImportedDatasetPoints(points, metadata, replaceDatasetId)`: compara pontos recebidos com os registros existentes no banco e contabiliza `ParkingUpsertResult(processed, inserted, updated, unchanged)`.
     - **Preservação de dados comunitários (`mergePreservingCommunityFields`)**: mantém `createdAt`, `fieldVerificationState`, `lastCommunityVerificationAt`, `localConfirmationCount`, `localReportCount` e o status `UNDER_REVIEW` em reimportações oficiais.
     - **Pontos ausentes e `replaceDatasetId`**: quando `replaceDatasetId` é `null` (ou vazio), registros ausentes no novo CSV permanecem intactos; quando `replaceDatasetId` é informado e há pontos importados, `dao.deleteRemovedDatasetPoints` remove pontos do mesmo `sourceType` e `datasetId` ausentes na nova lista.
     - **Limitação atual de atomicidade**: `upsertImportedDatasetPoints` ainda não executa dentro de `@Transaction` no DAO. Como demonstrado por `AtomicityVerificationTest`, uma falha ao gravar `parking_import_metadata` após `upsertParkingPoints` mantém os pontos persistidos sem o registro de metadados correspondente.
   - `motopark/data/MotoParkPreferences.kt`: armazena viewport inicial da cidade, app de navegação preferido, timestamps/hash de sincronização PBH, provedor de tiles e pseudônimo local (`UUID`) em `SharedPreferences`.

4. **`motopark/geo/` e `motopark/importer/` (Geoprocessamento e Importação PBH)**
   - `geo/CoordinateConverter.kt` (`Proj4jCoordinateConverter`): converte coordenadas WKT `POINT (easting northing)` de `EPSG:31983` (SIRGAS 2000 / UTM Zona 23S, padrão da PBH) para `WGS84` (`EPSG:4326`).
   - `geo/MotoParkMapProvider.kt`: configura `osmdroid` em conformidade com a política de uso de tiles OSM (User-Agent `RoutePro-MotoPark`, cache em disco limitado a 64 MB e fila de download reduzida).
   - `importer/PbhMotofreteCsvParser.kt`: interpreta CSVs da PBH (`;` ou `,`), agrupa múltiplas regras de horário/dias no mesmo ponto físico e produz `CsvImportParseResult` com IDs determinísticos (`pbh_motofrete_<hash>` ou `import_<hash>`).
   - `importer/ParkingCsvImporter.kt`: abre `app/src/main/assets/motopark/pbh_motofrete_20261103.csv`, executa `PbhMotofreteCsvParser().parse(...)`, delega para `RoomParkingRepository.upsertImportedDatasetPoints(..., replaceDatasetId = null)` e retorna `ImportResult`.
   - `importer/PbhOpenDataService.kt` e `MotoParkSyncWorker.kt`: garantem a carga do snapshot embarcado na primeira execução (`ensureBundledSeedImported`), consultam a API CKAN da PBH (`dados.pbh.gov.br`, respeitando intervalo mínimo de 24h entre checagens automáticas e ciclo semanal de 7 dias no WorkManager) e permitem importação manual de CSV via URI.

5. **`logic/`, `voice/`, `ai/` e `navigation/` (Roteamento, Voz, Segurança e Apps Externos)**
   - `logic/RiskEngine.kt`, `logic/AdaptiveRoutingEngine.kt`, `logic/NavigationEngine.kt`: calculam risco por eventos locais/externos e período noturno, avaliam rotas OSRM alternativas e disparam recálculo quando há desvio superior a 70 m por 3 segundos.
   - `logic/VoiceAlertManager.kt`, `logic/VoiceController.kt` e `voice/VoiceEngine.kt`: síntese de voz (`TextToSpeech`) e reconhecimento de fala (`SpeechRecognizer`) configurados para `pt-BR` (`Locale("pt", "BR")` / `"pt-BR"`), tratando comandos de destino e alertas de emergência/via (`buraco`, `blitz`, `polícia`, `assalto`, `socorro`).
   - `navigation/ExternalNavigationLauncher.kt`: abre navegação curva a curva no Google Maps, Waze, seletor `geo:` ou navegador como fallback, além de permitir compartilhamento de pontos.

## Fluxo Real de Importação CSV

1. **Carga inicial (`MainActivity.maybeRunInitialImport` ou `MotoParkViewModel`)**:
   - Na inicialização sem metadados prévios, `ParkingCsvImporter.importCsv(context)` lê `assets/motopark/pbh_motofrete_20261103.csv`.
2. **Parsing (`PbhMotofreteCsvParser`)**:
   - Valida cabeçalhos (`GEOMETRIA` ou `LATITUDE`/`LONGITUDE`), converte projeção UTM 23S (`EPSG:31983`) para WGS84, agrupa regras repetidas por ponto físico e gera `MotorcycleParkingPoint` + `ParkingImportMetadata`.
3. **Persistência (`RoomParkingRepository.upsertImportedDatasetPoints`)**:
   - Classifica cada ponto como inserido (`inserted`), atualizado por mudança oficial relevante (`updated`) ou inalterado (`unchanged`), preservando confirmações e reportes comunitários locais.
   - Persiste os pontos em `parking_points` e os metadados em `parking_import_metadata`.

## Localização (Português do Brasil — `pt-BR`)

- Recursos padrão (`app/src/main/res/values/strings.xml`) e explícitos (`app/src/main/res/values-pt-rBR/strings.xml`) mantidos sincronizados em `pt-BR`.
- Textos da UI (`MainActivity`, `NavigationUI`, `MotoParkBadgesAndStates`, `MotoParkMap`), feedback de estado (`MotoParkViewModel`) e alertas/reconhecimento de voz (`VoiceAlertManager`, `VoiceEngine`) utilizam recursos e mensagens em Português do Brasil adequadas ao contexto de Belo Horizonte/MG.

## Decisões de Design e Trade-offs

- **Offline-first com Room**: o dataset embarcado da PBH permite operação imediata sem internet, atualizado periodicamente via CKAN quando há conexão.
- **Contribuições estritamente locais (`LocalOnlyParkingCommunitySyncGateway`)**: confirmações, reportes e sugestões ficam salvos apenas no dispositivo com pseudônimo local, evitando simular consenso compartilhado antes de existir moderação remota.
- **Importação sem `@Transaction` único**: trade-off conhecido e documentado em teste (`AtomicityVerificationTest`), pendente para etapa dedicada de atomicidade.
