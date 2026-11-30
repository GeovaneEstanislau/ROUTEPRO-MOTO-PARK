# RoutePro MotoPark

**RoutePro** is an Android application that provides navigation and routing assistance for delivery drivers, with a specialized module for managing **MotoPark** public parking data. The app integrates various data sources, uses Room for local persistence, and offers a UI for visualizing parking locations.

## Architecture Overview

- **UI Layer** – Jetpack Compose / Android Views located under `app/src/main/java/com/contextual/navigation/ui/` and `motopark/ui/`.
- **Domain Layer** – Business rules and models (`motopark/domain/`).
- **Data Layer** – Repository pattern with Room DAO (`motopark/data/`), CSV importers (`motopark/importer/`), and sync workers.
- **Navigation** – Handles external navigation apps (Google Maps, Waze) via `logic/ExternalNavigationLauncher.kt`.
- **Background Workers** – Periodic sync and risk evaluation using WorkManager.

The project follows a clean‑architecture style with separation between UI, domain, and data.

## Prerequisites

- **Android Studio Flamingo (2022.2.1)** or newer.
- **JDK 21**.
- **Android SDK** targeting API level 33.
- **Gradle 8.5** (wrapper included).

## Building & Running

```bash
# Clone the repository (if not already cloned)
git clone https://github.com/GeovaneEstanislau/ROUTEPRO-MOTO-PARK.git
cd ROUTEPRO-MOTO-PARK

# Open in Android Studio and let it download dependencies
# Or build from command line:
./gradlew assembleDebug   # builds the debug APK
./gradlew installDebug    # installs on a connected device/emulator
```

The app can be launched from Android Studio with the `app` module selected.

## Project Structure

```
RoutePro/
├─ app/                     # Android app module
│  ├─ src/main/java/        # Production Kotlin code
│  │  └─ com/contextual/navigation/
│  │      ├─ MainActivity.kt
│  │      ├─ motopark/      # MotoPark specific code
│  │      │   ├─ importer/   # CSV importers
│  │      │   ├─ data/       # Room entities & DAO
│  │      │   ├─ domain/     # Business models & rules
│  │      │   └─ ui/         # UI components for parking
│  └─ src/test/java/        # Unit tests
│      └─ com/contextual/navigation/motopark/
│          ├─ ParkingCsvImporterTest.kt
│          ├─ AtomicityVerificationTest.kt
│          └─ ...
├─ docs/                    # Documentation (generated alongside code)
│  ├─ arquitetura.md
│  └─ guia-uso.md
└─ README.md                # Project overview (this file)
```

## Documentation

- Detailed architecture description: `docs/arquitetura.md`
- Usage guide, commands, testing and troubleshooting: `docs/guia-uso.md`

---
*Keep the documentation synchronized with code changes. If you add new modules or change existing ones, update the corresponding sections here and in the docs folder.*