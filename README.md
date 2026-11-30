# RoutePro MotoPark

**RoutePro MotoPark** é um aplicativo Android de navegação inteligente e apoio operacional para motociclistas e entregadores, com foco inicial no contexto urbano de **Belo Horizonte (MG)**. O módulo **MotoPark** integra o dataset oficial de *Estacionamento Público Motofrete* da Prefeitura de Belo Horizonte (PBH / BHTrans / Prodabel), realiza conversão de coordenadas (`EPSG:31983` para `WGS84`), persiste os dados localmente com **Room** e preserva contribuições comunitárias registradas no dispositivo.

## Visão Geral da Arquitetura

- **Camada de UI (`app/src/main/java/com/contextual/navigation/ui/`, `motopark/ui/`)**: telas e componentes Jetpack Compose com mapa OpenStreetMap (`osmdroid`), badges de status, banners offline e estado de permissões.
- **ViewModels (`ui/MainViewModel.kt`, `motopark/ui/MotoParkViewModel.kt`)**: gerenciamento reativo de estado (`State` / `StateFlow`), filtros por tipo/distância e integração com entregas (`DeliveryParkingBridge`).
- **Camada de Domínio (`motopark/domain/`, `delivery/DeliveryModels.kt`)**: modelos de estacionamento e entregas, cálculo geodésico (`GeoDistanceCalculator`), filtros (`ParkingFilterEngine`) e políticas de verificação (`VerificationPolicy`).
- **Camada de Dados (`data/DataLayer.kt`, `motopark/data/`, `delivery/DeliveryRepository.kt`)**: banco Room `AppDatabase` (versão 7, com `MIGRATION_6_7`), DAOs (`NavigationDao`, `MotoParkDao`, `DeliveryDao`) e `RoomParkingRepository`.
- **Importação e Sincronização (`motopark/importer/`, `motopark/geo/`)**: parser CSV `PbhMotofreteCsvParser`, importador `ParkingCsvImporter`, cliente do portal CKAN da PBH `PbhOpenDataService`, conversor de projeção `Proj4jCoordinateConverter` e worker periódico `MotoParkSyncWorker`.
- **Navegação, Voz e Segurança (`logic/`, `navigation/`, `voice/`, `ai/`)**: roteamento adaptativo, motor de risco (`RiskEngine`), alertas por voz em Português do Brasil (`pt-BR`) e disparador de navegação externa para Google Maps e Waze (`ExternalNavigationLauncher`).

Para detalhes completos sobre fluxos, entidades e trade-offs reais do código, consulte [docs/arquitetura.md](docs/arquitetura.md).

## Pré-requisitos Reais

- **JDK 21** instalado com a variável de ambiente `JAVA_HOME` configurada.
- **Android SDK** com `compileSdk = 35` e `targetSdk = 34` (`minSdk = 24`).
- **Gradle Wrapper 9.3.1** incluído no repositório (`gradlew` / `gradlew.bat`).
- **Android Studio** atualizado (compatível com AGP `9.1.0` e Kotlin `2.2.10`).

## Como Configurar, Compilar e Testar

```powershell
# Clonar o repositório
git clone https://github.com/GeovaneEstanislau/ROUTEPRO-MOTO-PARK.git
cd ROUTEPRO-MOTO-PARK

# Definir JDK 21 (exemplo no Windows PowerShell)
$env:JAVA_HOME = 'C:\Users\Geovane\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2'

# Rodar todos os testes unitários
.\gradlew.bat testDebugUnitTest

# Gerar APK de debug
.\gradlew.bat assembleDebug

# Instalar em dispositivo/emulador conectado via ADB
.\gradlew.bat installDebug
```

Em Linux/macOS (e no workflow de CI), utilize `./gradlew testDebugUnitTest assembleDebug`.

Instruções detalhadas de uso, importação de CSV e solução de problemas estão em [docs/guia-uso.md](docs/guia-uso.md).

## Estrutura do Projeto

```text
RoutePro/
├─ .github/workflows/
│  └─ android-ci.yml                              # Pipeline de CI (testDebugUnitTest + assembleDebug)
├─ app/
│  ├─ build.gradle.kts                             # Configuração Android/Compose/Room/Proj4J
│  └─ src/
│     ├─ main/
│     │  ├─ AndroidManifest.xml                    # Permissões e queries (Google Maps / Waze)
│     │  ├─ assets/motopark/pbh_motofrete_20261103.csv  # Base oficial embarcada da PBH
│     │  ├─ java/com/contextual/navigation/
│     │  │  ├─ MainActivity.kt                     # Atividade principal, GPS, voz e telemetria
│     │  │  ├─ ai/NavigationAI.kt                  # Interpretação de intenção e alertas com IA
│     │  │  ├─ data/DataLayer.kt                   # AppDatabase (Room v7) e NavigationDao
│     │  │  ├─ delivery/                           # Fila de entregas e ponte com MotoPark
│     │  │  ├─ logic/                              # Roteamento, risco, geocodificação e TTS
│     │  │  ├─ motopark/
│     │  │  │  ├─ data/                            # Entidades Room, MotoParkDao e RoomParkingRepository
│     │  │  │  ├─ domain/                          # Modelos, filtros geodésicos e regras de validação
│     │  │  │  ├─ geo/                             # Conversor EPSG:31983 -> WGS84 e provedor de mapa
│     │  │  │  ├─ importer/                        # Parser CSV, importador e sincronização CKAN PBH
│     │  │  │  └─ ui/                              # MotoParkMap, badges, estados e MotoParkViewModel
│     │  │  ├─ navigation/ExternalNavigationLauncher.kt  # Integração com Google Maps e Waze
│     │  │  ├─ ui/                                 # NavigationUI.kt e MainViewModel.kt
│     │  │  └─ voice/VoiceEngine.kt                # Reconhecimento de voz e TTS (pt-BR)
│     │  └─ res/
│     │     ├─ values/strings.xml                  # Strings padrão em pt-BR
│     │     └─ values-pt-rBR/strings.xml           # Localização explícita pt-BR
│     └─ test/java/com/contextual/navigation/
│        ├─ ExampleUnitTest.kt
│        ├─ RiskEngineTest.kt
│        └─ motopark/
│           ├─ AtomicityVerificationTest.kt
│           ├─ MotoParkImportIntegrityTest.kt
│           ├─ ParkingCsvImporterTest.kt
│           └─ PbhMotofreteCsvParserTest.kt
├─ docs/
│  ├─ arquitetura.md                               # Arquitetura detalhada e fluxos de dados
│  └─ guia-uso.md                                  # Pré-requisitos, comandos, CSV e troubleshooting
├─ gradle/libs.versions.toml                       # Catálogo de dependências (AGP 9.1.0, Kotlin 2.2.10)
└─ README.md                                       # Visão geral do projeto (este arquivo)
```

## Documentação

- [Arquitetura do Sistema](docs/arquitetura.md)
- [Guia de Uso, Build e Testes](docs/guia-uso.md)
