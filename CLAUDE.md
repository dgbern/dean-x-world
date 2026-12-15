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
- **Phase 4 (Hybrid API Integration):** Connect the `ProphetRepository` to a free-tier LLM API (e.g., Gemini API) using compact JSON state summaries (`ProphetContext`) for natural Prophet dialogue and command parsing, real artifact generation (`compose`), revisions, and a `DivinePreference` memory table. Swap the implementation in `AppContainer`; keep `LocalProphetRepository` as the offline fallback.

## 4. Workflow Rules
- Always refer to `DESIGN.md` before designing new mechanics.
- Keep files modular and concise.
- On-device tests: `connectedDebugAndroidTest` **uninstalls the app afterwards and wipes the user's world**. Back up the DB first (`adb exec-out run-as com.deanxworld cat databases/dean_x_world.db` plus `-wal`/`-shm`), or install both APKs with `adb install -r` and run `adb shell am instrument -w com.deanxworld.test/androidx.test.runner.AndroidJUnitRunner`.
- After every significant change, provide the exact Gradle build/test command or verification steps to confirm compilation.