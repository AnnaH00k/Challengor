# Challengor – developer documentation

This documentation explains how Challengor is built, so you can understand and change the project on your own.
All diagrams are [Mermaid](https://mermaid.js.org/) and render directly in:

- **Android Studio / IntelliJ**: open a Markdown file → preview (top right, "Preview"). If diagrams show as code:
  *Settings → Languages & Frameworks → Markdown → Markdown Extensions → Mermaid*.
- **GitHub**: renders Mermaid automatically.
- **The developer portal** `docs/dev/` (password protected, see below): mind map, all diagrams, pages, the A4 wall map and the A4 class map.

> Why `documentation/` and not `docs/`? `docs/` is the public GitHub Pages website (landing page and web app).
> Everything there is public on the internet. The only developer page there, `docs/dev/index.html`, is encrypted.

## Contents

| No. | Document | What it is about |
|---|---|---|
| 1 | [Overview](01-overview.md) | What the app does, modules, technologies, target platforms |
| 2 | [Architecture](02-architecture.md) | Layers, components, `AppContainer`, `expect`/`actual`, source sets |
| 3 | [Data model](03-data-model.md) | Class diagrams of all models, `LocalState`, persistence, migration |
| 4 | [Flows (sequence diagrams)](04-flows.md) | App start, ticking off a task, timer, notifications, backup, work timelapse |
| 5 | [UI and navigation](05-ui-navigation.md) | Navigation graph, screens ↔ ViewModels, the UI state pattern, theme |
| 6 | [Platforms](06-platforms.md) | Android, iOS, desktop, web, server: what is platform specific |
| 7 | [Change guide](07-change-guide.md) | **Where to start**: "I want to change X – which files?" plus pitfalls |
| 8 | [Tests, build and release](08-tests-build-release.md) | Running tests, building, publishing, keeping these docs up to date |
| 9 | [Pages](09-pages.md) | Every screen and route: composable, ViewModel, what it shows, where it leads, screenshots |
| – | [Testing](testing.md) | Test conventions and helpers (written separately) |
| – | [Cloud sync setup](sync-cloud-setup.md) | Registering the app with Microsoft Entra and Google Cloud for OneDrive and Google Drive sync |
| – | [Generated](generated/README.md) | Diagrams and tables generated from the code (see below) |

## Generated documentation

`documentation/generated/` is **generated from the source code** by `tools/docgen`. Never edit it by hand:
change the code and run

```shell
./gradlew :tools:docgen:run
```

| File | Content |
|---|---|
| [models.md](generated/models.md) | Class diagram of every `@Serializable` model and `LocalState` |
| [navigation.md](generated/navigation.md) | Route graph from `Routes.kt` and every `navigate(...)` in `App.kt` |
| [pages.md](generated/pages.md) | Route → composable → ViewModel → navigation targets |
| [platforms.md](generated/platforms.md) | Every `expect` and the source sets with an `actual` |
| [repositories.md](generated/repositories.md) | What `AppContainer` builds and which models each repository touches |
| [structure.md](generated/structure.md) | Modules, source sets and packages with file counts |
| [mindmap.md](generated/mindmap.md) | The whole app as a [markmap](https://markmap.js.org/) mind map |
| [wallmap/](generated/wallmap/) | The mind map cut into A4 tiles to print and glue on a wall |
| [classmap/](generated/classmap/) | UML class diagram of every class, file and `expect` (fields, functions, lines), cut into A4 tiles the same way |

The pre-commit hook (`.githooks/pre-commit`, install once with `scripts/install-hooks.sh` or `.ps1`) runs the
generator whenever a commit contains `.kt`/`.kts` files and adds the result to the commit.

### Developer portal (`docs/dev/`)

The generator also writes `docs/dev/index.html`: one page with tabs **Mindmap** (clickable, collapsible, search),
**Diagrams**, **Pages**, **Platforms**, **Docs**, **Wall map** and **Class map** (each a zoomable view with search, plus the A4 sheets to print and "Export SVG").
Its content is encrypted (AES-256-GCM, key from PBKDF2-SHA256) with the password in the git-ignored file
`docs.password` in the repository root. Without that file the generator skips the portal and prints a warning.

## The essentials in 30 seconds

```mermaid
flowchart LR
    UI["Compose screens<br/>(ui/screens)"] -->|calls actions| VM["ViewModels"]
    VM -->|calls| REPO["Repositories<br/>(data/*Repository)"]
    REPO -->|"store.update { }"| STORE["LocalStore<br/>StateFlow of LocalState"]
    STORE -->|JSON| SET[("Settings<br/>key-value storage")]
    STORE -->|state flow| VM
    VM -->|uiState| UI
    REPO -.->|pure logic| DOM["shared/domain<br/>(calculations)"]
```

1. **All app data is one object**, `LocalState`, stored as JSON (`data/LocalState.kt`).
2. **Every change** goes through `LocalStore.update { state -> state.copy(...) }`, usually from a repository.
3. **Screens never read the store directly**: ViewModels build a UI state from `LocalState` (`uiStateOf`, `ui/ViewModels.kt`).
4. **Calculations** (progress, streaks, recurrence, catch-up, earnings …) are pure functions in the `shared` module (`domain/`), easy to test.
5. **Platform code** (camera, notifications, ads, purchases, files) sits behind `expect` functions and interfaces.
6. **There is no server sync (yet)**: everything is stored on the device. The `server` module is only a Ktor skeleton.

Last full review of these docs: 3 Dec 2026. The generated files always state the commit they were generated from.
