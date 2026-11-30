# Challengor – Entwicklerdokumentation

Diese Doku erklärt, wie Challengor aufgebaut ist, damit du das Projekt ohne Hilfe verstehen und ändern kannst.
Alle Diagramme sind [Mermaid](https://mermaid.js.org/) und werden direkt angezeigt in:

- **Android Studio / IntelliJ**: Markdown-Datei öffnen → Vorschau (rechts oben „Preview“). Falls Diagramme als Code erscheinen:
  *Settings → Languages & Frameworks → Markdown → Markdown Extensions → Mermaid* aktivieren.
- **GitHub**: rendert Mermaid automatisch.

> Warum `documentation/` und nicht `docs/`? `docs/` ist die öffentliche GitHub-Pages-Website (Landingpage + Web-App).
> Alles dort wäre öffentlich im Netz.

## Inhalt

| Nr. | Dokument | Worum es geht |
|---|---|---|
| 1 | [Überblick](01-ueberblick.md) | Was die App kann, Module, Technologien, Zielplattformen |
| 2 | [Architektur](02-architektur.md) | Schichten, Komponenten, `AppContainer`, `expect`/`actual`, Source-Sets |
| 3 | [Datenmodell](03-datenmodell.md) | Klassendiagramme aller Modelle, `LocalState`, Persistenz, Migration |
| 4 | [Abläufe (Sequenzdiagramme)](04-ablaeufe.md) | App-Start, Task abhaken, Timer, Benachrichtigungen, Backup, Work-Timelapse |
| 5 | [UI & Navigation](05-ui-navigation.md) | Navigationsgraph, Screens ↔ ViewModels, UI-State-Muster |
| 6 | [Plattformen](06-plattformen.md) | Android, iOS, Desktop, Web, Server – was jeweils plattformspezifisch ist |
| 7 | [Änderungsleitfaden](07-aenderungsleitfaden.md) | **Ansatzpunkte**: „Ich will X ändern – wo fange ich an?“ + Stolperfallen |
| 8 | [Tests, Build & Release](08-tests-build-release.md) | Tests ausführen, bauen, veröffentlichen |

## Das Wichtigste in 30 Sekunden

```mermaid
flowchart LR
    UI["Compose-Screens<br/>(ui/screens)"] -->|ruft Aktionen| VM["ViewModels"]
    VM -->|ruft| REPO["Repositories<br/>(data/*Repository)"]
    REPO -->|"store.update { }"| STORE["LocalStore<br/>StateFlow mit LocalState"]
    STORE -->|JSON| SET[("Settings<br/>Key-Value-Speicher")]
    STORE -->|state-Flow| VM
    VM -->|uiState| UI
    REPO -.->|reine Logik| DOM["shared/domain<br/>(Berechnungen)"]
```

1. **Alle App-Daten sind ein einziges Objekt** `LocalState`, gespeichert als JSON (`data/LocalState.kt`).
2. **Jede Änderung** läuft über `LocalStore.update { state -> state.copy(...) }` – meist aus einem Repository.
3. **Screens lesen nie direkt**: ViewModels bauen aus `LocalState` einen UI-State (`uiStateOf`, `ui/ViewModels.kt`).
4. **Berechnungen** (Fortschritt, Streaks, Wiederholungen, Catch-up …) sind reine Funktionen im Modul `shared` (`domain/`), gut testbar.
5. **Plattformcode** (Kamera, Benachrichtigungen, Werbung, Käufe, Dateien) steckt hinter `expect`-Funktionen und Interfaces.
6. **Es gibt (noch) keinen Server-Sync** – alles ist lokal auf dem Gerät. Das Modul `server` ist nur ein Ktor-Gerüst.

Stand der Doku: 30.11.2026, Commit `83cfa8c`.
