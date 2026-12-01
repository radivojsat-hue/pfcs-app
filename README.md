# PFCS for Android

Mobile version of PFCS (Personal Finance Control System), the Excel 365 workbook.
Compose Multiplatform: Android first, iPhone later from the same code.

## What is where
- `shared/src/commonMain/kotlin/app/pfcs/core` – data model and all rules from `modPFCS_v1_15.bas`
  (saving, refunds, transfers and fees, void/restore, budget, settings, accounts, categories, backup).
- `shared/src/commonMain/kotlin/app/pfcs/data` – SQLite storage (SQLDelight); tables match the workbook tables.
- `shared/src/commonMain/kotlin/app/pfcs/ui` – screens: Dashboard, Transactions, Entry form, Budget, Setup.
- `androidApp` – the Android app (MainActivity, icon, file picker for backups).
- `shared/src/commonTest` – the workbook acceptance tests (TEST CASES AT-xx) run against the engine.

## Build
Needs JDK 17+ and the Android SDK (platform 35).

    ./gradlew :shared:jvmTest              # tests, plus screenshots in shared/build/screens
    ./gradlew :androidApp:assembleDebug    # APK in androidApp/build/outputs/apk/debug

GitHub Actions builds the APK on every push (Actions tab → latest run → artifact `pfcs-debug-apk`).
