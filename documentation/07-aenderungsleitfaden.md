# 7. Änderungsleitfaden – wo setze ich an?

Für typische Änderungen steht hier, **welche Dateien** du in welcher **Reihenfolge** anfasst und worauf du achten musst.

```mermaid
flowchart TD
    Q{"Was willst du ändern?"}
    Q -->|Aussehen / Text / Layout| UI["ui/screens/... oder ui/components/...<br/>→ 7.1"]
    Q -->|Rechenregel: Fortschritt, Streak,<br/>Wiederholung, Catch-up, Badges| DOM["shared/domain/...<br/>→ 7.2"]
    Q -->|Neues gespeichertes Feld| MOD["shared/model + ggf. Migration<br/>→ 7.3"]
    Q -->|Neue Nutzeraktion| ACT["Repository → ViewModel → Screen<br/>→ 7.4"]
    Q -->|Neuer Screen| SCR["Routes.kt → App.kt → Screen + VM<br/>→ 7.5"]
    Q -->|Plattformfunktion| PLAT["expect in commonMain + actual je Plattform<br/>→ 7.6"]
    Q -->|Benachrichtigungen| NOT["notifications/NotificationPlanner.kt<br/>→ 7.7"]
    Q -->|Werbung / Käufe| MON["AdsConfig, AdUnits, BillingClient<br/>→ 7.8"]
```

## 7.1 UI ändern

- Screen finden: Tabelle in [UI & Navigation](05-ui-navigation.md#52-screens--viewmodels--repositories).
- Wiederverwendbare Bausteine liegen in `ui/components/`. Vor dem Neubauen dort suchen (`MainButton`, `MainTextInput`, `TopBars`, …).
- Farben nur über `MaterialTheme.colorScheme` bzw. `ui/theme/` – nie hart codiert, sonst stimmt Light/Dark nicht.
- Werte, die der Screen anzeigt, kommen aus `uiState`. Fehlt etwas, erweitere die UI-State-Klasse und deren `build`-Funktion,
  statt im Composable selbst `LocalState` zu durchsuchen.
- Schnell ausprobieren: Desktop (`./gradlew :composeApp:run`) startet am schnellsten; Compose Hot Reload ist eingebunden.

## 7.2 Eine Regel ändern (Domäne)

| Regel | Datei |
|---|---|
| Wann ist eine Task an einem Tag fällig? | `shared/.../domain/Recurrence.kt` (`isDueOn`, `tasksForDay`) |
| Zeitfenster einer Teilnahme, bearbeitbare Tage | `domain/Schedule.kt` (`windowFor`, `canEditDay`) |
| Fortschritt, „geschafft“, Ziele | `domain/Progress.kt` (`ProgressCalculator`) |
| Nachholen verpasster Arbeit | `domain/CatchUp.kt` (`CatchUpPlanner`) |
| Streaks & Freezes | `domain/Streaks.kt` (`StreakCalculator`) |
| Badges | `domain/Badges.kt` (`Badge`-Enum + `BadgeCalculator`) |
| Validierung beim Erstellen | `domain/ChallengeDraft.kt` (`validate()`), `domain/Validation.kt` |
| Zeitstatistik | `domain/TimeStats.kt` |
| Kalender-Wiederholung, .ics | `domain/CalendarEvents.kt`, `domain/IcsWriter.kt` |

Vorgehen: Test in `shared/src/commonTest/.../domain/<Name>Test.kt` anpassen oder schreiben → Regel ändern →
`./gradlew :shared:jvmTest`. Domänenfunktionen haben keine Seiteneffekte, daher reicht der Test.

## 7.3 Ein Feld zu einem Modell hinzufügen

```mermaid
flowchart LR
    A["1. Feld mit Default-Wert<br/>in shared/model/X.kt"] --> B{"Alte Daten ohne<br/>dieses Feld ok?"}
    B -->|ja, Default passt| C["fertig – keine Migration<br/>(ignoreUnknownKeys + Defaults)"]
    B -->|nein: umbenennen, entfernen,<br/>Werte umrechnen| D["2. LocalState.SCHEMA_VERSION + 1<br/>3. Schritt in LocalStore.migrate()<br/>4. Kommentar bei SCHEMA_VERSION"]
    C --> E["5. ImportValidation.kt:<br/>neues Feld prüfen/begrenzen"]
    D --> E
    E --> F["6. Repository setzt das Feld,<br/>UI-State zeigt es an"]
    F --> G["7. Tests: SerializationTest,<br/>LocalStoreTest, TransferRepositoryTest"]
```

> ⚠️ **Immer einen Default-Wert** angeben. Ohne Default können vorhandene Daten und alte Backups nicht mehr gelesen werden.
> `LocalStore` legt dann zwar eine Sicherung des Rohtexts an (`state_v2_corrupt_…`), aber der Nutzer sieht leere Daten.

> ⚠️ `@SerialName`-Werte von sealed Klassen (`"relative"`, `"daily"`, …) **nie ändern** – sie stehen in gespeicherten Daten.

> ⚠️ Backups kommen von außen. Jedes neue Feld muss in `data/ImportValidation.kt` begrenzt werden (Länge, Bereich, Referenzen).

## 7.4 Eine neue Nutzeraktion (Schreibpfad)

1. **Repository** (`composeApp/.../data/XRepository.kt`): Methode schreiben, die
   - Vorbedingungen prüft (gibt es das Objekt? gehört es dem Nutzer? `canEditDay`?),
   - `clock.nowMillis()` für `updatedAt` nutzt, `newId()` für neue IDs,
   - **genau einmal** `store.update { state -> state.copy(...) }` aufruft,
   - `Boolean` oder ein Ergebnisobjekt zurückgibt (kein Exception-Werfen für erwartbare Fälle).
2. **ViewModel**: dünne Methode, die das Repository aufruft (`suspend` → `viewModelScope.launch`).
3. **Screen**: Callback an Button/Gesture.
4. **Test**: `composeApp/src/commonTest/.../data/XRepositoryTest.kt` mit `TestSupport.kt` (fester `AppClock`, `MapSettings`).

Neues Repository? → In `AppContainer` als `val` anlegen und verdrahten.

## 7.5 Einen neuen Screen anlegen

1. Route in `ui/navigation/Routes.kt`: `@Serializable data object FooRoute` oder `data class FooRoute(val id: String)`
   (Datum als ISO-String übergeben, nicht als `LocalDate`).
2. ViewModel `ui/screens/foo/FooViewModel.kt` mit `uiStateOf(container.store) { ... }`.
3. Composable `ui/screens/foo/FooScreen.kt(viewModel, onBack, ...)`.
4. In `App.kt` im `NavHost`: `composable<FooRoute> { entry -> val route = entry.toRoute<FooRoute>(); FooScreen(viewModel { FooViewModel(container, ...) }, onBack = navController::goBack) }`.
5. Von einem anderen Screen per Callback navigieren (`navController.navigate(FooRoute(...))`). Screens kennen den `NavController` nicht.
6. Neuer **Dashboard-Tab** statt Screen? → `DashboardSection`-Enum in `ui/screens/dashboard/DashboardScreen.kt` erweitern.

## 7.6 Eine Plattformfunktion hinzufügen

1. In `commonMain` ein Interface + `expect fun provideX(): X` (bzw. `@Composable expect fun rememberX()`) und ein `NoX`-Objekt mit `isSupported = false`.
2. `actual` in **jedem** Blatt-Source-Set, das es nicht über eine Gruppe erbt: `androidMain`, `iosMain`, `jvmMain`, `webMain`
   (oder einmal in `nonWebMain` / `mobileMain`, wenn es für die ganze Gruppe gleich ist).
3. Braucht das Repository es: Konstruktorparameter in `AppContainer` mit Default `provideX()`, damit Tests ein Fake übergeben können.
4. iOS-API nur als Swift-Paket verfügbar? → Bridge-Interface in `iosMain`, Swift-Implementierung in `iosApp/`, Registrierung in `iOSApp.swift` (siehe `AdsBridge`).
5. Android-Berechtigung/Komponente → `AndroidManifest.xml`.

## 7.7 Benachrichtigungen ändern

- **Was/wann** benachrichtigt wird: `notifications/NotificationPlanner.kt` (reine Logik, Test: `NotificationPlannerTest`).
- **Einstellungen** (Morgen-Uhrzeit, Countdown): `notifications/NotificationSettings.kt` + `ui/components/notifications/NotificationSettingsUi.kt`.
- **Buttons** in Benachrichtigungen: `NotificationAction` + `NotificationCenter.handle(...)`.
- **Darstellung**: Android `AndroidNotifications.kt`, iOS `IosNotifications.kt` / `LiveActivities.swift`.

## 7.8 Werbung & Käufe

| Was | Wo |
|---|---|
| Werbung global an/aus, Modus pro Plattform | `ui/components/AdSlot.kt` → `AdsConfig` (`mode`, `adFree`, `activeMode`) |
| Ad-Unit-IDs | `ui/components/AdUnits.kt` |
| Platz für ein Banner | `AdSlot(placement, format)` im Screen |
| Belohnte Werbung (Streak-Freeze, Werbefrei-Tag) | `ui/components/RewardedAd.kt` (`rememberAdGate`) |
| Produkte, Preise | `data/billing/BillingClient.kt` (`SupportProduct`) |
| Werbefrei-Status | `EntitlementRepository` → `syncAdFree` → `AdsConfig.setAdFree` |
| Store-Anbindung | `androidMain/.../GooglePlayBilling.kt`, `iosMain/.../StoreKitBridge.kt` + `iosApp/iosApp/Store.swift` |

## 7.9 Stolperfallen (Checkliste)

- [ ] **Abfragen filtern `deleted`/`left`?** Am besten nur die Helfer aus `Queries.kt` nutzen.
- [ ] **Keine `Clock.System`-Aufrufe** in Repositories/Domain – immer `AppClock` bzw. `today` als Parameter.
- [ ] **Kein zweiter `AppContainer`** außerhalb von Tests.
- [ ] **Persönliche Challenge** (`personal = true`) ausschließen, wo Challenges gelistet, gezählt, exportiert werden.
- [ ] **Teure Berechnung im UI-State?** Läuft schon auf `Dispatchers.Default`, wird aber bei *jeder* Datenänderung neu berechnet.
- [ ] **`kotlinx-datetime` nicht einfach updaten** (Grund steht in `libs.versions.toml`).
- [ ] **Geheimnisse** (`keystore.properties`, `Secrets.xcconfig`) nie committen.
- [ ] **`docs/`** ist öffentlich (GitHub Pages).
- [ ] **Version erhöhen** vor jedem Store-Upload (siehe [Build & Release](08-tests-build-release.md)).
- [ ] **`.claude/worktrees/`** enthält alte Arbeitskopien früherer Sessions – nicht dort ändern; der echte Code liegt unter `composeApp/`, `shared/`, `server/`, `iosApp/`.
