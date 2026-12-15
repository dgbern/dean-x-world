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
- **Phase 3 (Prophet & Dashboard UI):** Prophet's Executive Digest screen, Active Projects & Tech Tree viewer, Citizen/Role breakdown, and Command Input screen (using local rule-based Prophet parser first).
- **Phase 4 (Hybrid API Integration):** Connect the `ProphetRepository` to a free-tier LLM API (e.g., Gemini API) using compact JSON state summaries for natural Prophet dialogue and command parsing.

## 4. Workflow Rules
- Always refer to `DESIGN.md` before designing new mechanics.
- Keep files modular and concise.
- After every significant change, provide the exact Gradle build/test command or verification steps to confirm compilation.