# Engineering Guidelines & Rules for Claude

## 1. Tech Stack
- **Platform:** Android (Personal sideloaded APK, no Play Store dependencies)
- **Language:** Kotlin
- **UI:** Jetpack Compose (Material 3, clean minimalist data-first dashboard aesthetic)
- **Architecture:** MVVM with Clean Architecture separation (`data`, `domain`, `ui`)
- **Local Persistence:** Room Database (SQLite) for saving world state, citizens, tech tree, projects, and Prophet logs
- **Async:** Kotlin Coroutines & StateFlow

## 2. Strict Architectural Rules
1. **Offline-First Simulation:** The 1000x simulation engine must live in pure Kotlin (`domain/engine/`) with zero network or Android UI dependencies so it can be unit-tested easily.
2. **Never Put API Calls in the Simulation Loop:** The Prophet AI API layer must be strictly isolated behind a `ProphetRepository` interface with a local fallback implementation (mock/rule-based responses) so the app works 100% offline.
3. **Deterministic Offline Catch-Up:** Fast-forwarding elapsed time must be fast (under 500ms even for days of offline time) and must not block the Main thread.
4. **Preserve Working Code:** Do not refactor or delete working modules outside the current phase unless explicitly requested.

## 3. Phased Development Plan
Build strictly one phase at a time. Do not jump ahead.

- **Phase 1 (Core Engine & Persistence):** Data models (WorldState, Citizen, Role, TechNode, Project), Room Database setup, 200 seed characters, 1000x offline time calculator, Attention Bandwidth allocation, and basic autonomous R&D loop. Minimal debug UI to verify ticks and offline catch-up.
- **Phase 2 (Evolution & World Mechanics):** Role-Synthesis Matrix (Controlled Seeding with population cap), Creative Friction (Design Styles), and Trial-and-Error prototype loop.
- **Phase 3 (Prophet & Dashboard UI) — done (v0.3.0):** Top-down Live World canvas (pan/zoom, code-drawn zones, citizens moving by real assignments), Prophet's Executive Digest on launch (from `sim_event`, capped at 5,000 events / 1,000 trials), Command bar with a local rule-based Prophet parser behind `ProphetRepository` (decrees become `USER_COMMAND` work at priority 100), bottom tabs World / Civic / Projects / Tech Tree / Chronicle, Debug screen behind the top-bar dev icon. Room v3 (`prophet_command`, `world_state.lastDigestWorldMs`) via non-destructive `MIGRATION_2_3`.
- **Phase 4 (Hybrid API Integration) — done (v0.4.0):** `GeminiProphetRepository` (gemini-flash-latest, `X-goog-api-key`) behind `FallbackProphetRepository`, which answers with `LocalProphetRepository` on any failure. Real artifacts for finished decrees (poems, theses, code, dedications) written in the background by `ArtifactUseCase`, versioned in `artifact`; the Revise loop (`ReviseUseCase`) runs a revision project on citizen bandwidth; `divine_preference` stores learned taste rules that go into every prompt. Eras 3–5 (54 techs) and four new specialists. Room v4 via non-destructive `MIGRATION_3_4`.
- **Phase 5 (Pixel-Art Living Island) — done (v0.5.0):** The World tab is a procedural pixel-art island drawn entirely in code under `ui/world/island/` (pure Kotlin, unit-tested, built on `Dispatchers.Default`): `IslandGenerator` (terrain from `rngSeed`), `TownPlanner` (buildings by unlocked tech, homes by population, parks by Civic Planners/Architects, decor by dominant style, decreed buildings as permanent landmarks), `Bake` (terrain to one bitmap), `Sprites` (hand-coded pixel sprites), `Crowd` (each citizen's real workplace and role beat), `Roam` (per-citizen roaming state machine, idea exchanges), `Inspect` (inspector cards). `IslandCanvas` draws it with `FilterQuality.None`, steps the roamers, runs the day/night cycle and follow-cam, and handles pinch/double-tap zoom and tap-to-inspect. The engine and Room schema are unchanged (still v4). **Phase 5.1 (v0.5.1):** the Beautify decree (DESIGN.md §5.A and §7.H): an island-wide project open to every role; completed ones raise the island's beauty tier in `TownPlanner`. Still no engine or schema change. **Phase 5.2 (v0.5.2):** the conversational Prophet (DESIGN.md §8): `ChatUseCase` + `LocalChat` (offline, English/Tagalog/Taglish) + `GeminiChat` (JSON reply and action, Flash-Lite with minimal thinking), a chat sheet over the island, and the REMODEL action with motif sprites (`ui/world/island/Motifs.kt`). Room v5 adds `prophet_message` and `building_remodel` (MIGRATION_4_5 only creates tables). The engine is unchanged and makes no API calls. **Phase 5.3 (v0.5.3):** real-world research (DESIGN.md §9): COMMISSION decrees (a people's project that ends in a Markdown deliverable) and ANSWER replies (a clean Markdown answer in chat), the intro kept apart from the deliverable (Room v6, `MIGRATION_5_6` adds nullable columns only), Copy, and native PDF export/share (`ui/export/`, `domain/text/Markdown.kt`, FileProvider on `cache/pdf/`). The engine is unchanged.

## 4. Secrets
- The Gemini key lives **only** in the gitignored `local.properties` as `GEMINI_API_KEY=...`, read into `BuildConfig.GEMINI_API_KEY` at build time. Never hardcode it, log it, put it in tests, memory or docs, or commit it. Before every push run `git log -p --all | grep -c "<first 8 chars of the key>"` and expect 0.
- The optional override typed on the Debug screen is kept in private SharedPreferences (`prophet_settings`), excluded from Android backups.
- The key ends up inside the debug APK (that is how BuildConfig works). Fine for a personal sideloaded build; never distribute the APK.

## 5. Workflow Rules
- Always refer to `DESIGN.md` before designing new mechanics.
- Keep files modular and concise.
- The World tab is a view only: never feed island layout back into the simulation, and keep its planning off the main thread. Replan only when `TownInputs` (coarse, bucketed values) changes.
- On-device tests: `connectedDebugAndroidTest` **uninstalls the app afterwards and wipes the user's world**. Back up the DB first (`adb exec-out run-as com.deanxworld cat databases/dean_x_world.db` plus `-wal`/`-shm`), or install both APKs with `adb install -r` and run `adb shell am instrument -w com.deanxworld.test/androidx.test.runner.AndroidJUnitRunner`.
- After every significant change, provide the exact Gradle build/test command or verification steps to confirm compilation.