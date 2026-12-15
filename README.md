# Dean x World

Harmonic Post-Scarcity Civilization Simulator: a personal Android app. See `DESIGN.md` for the game design and `CLAUDE.md` for engineering rules.

## Status: Phase 1 (Core Engine & Persistence)

- Pure-Kotlin, deterministic, event-driven simulation engine in `domain/engine/` (no Android imports).
- 200 seed citizens over six primordial disciplines (Thinker, Maker, Builder, Observer, Storyteller, Organizer).
- 1000x time scale with offline catch-up on every app start.
- Attention Bandwidth (1 major task per citizen), autonomous R&D over a 30-node tech tree (eras 0–2), and a Knowledge Archive that upskills anyone not on research.
- Room database (schema v1, exported to `app/schemas/`).
- One debug screen: world clock, era, population, research progress, recent events, and buttons for +1 day, +1 year, "pretend I was away 1 h / 24 h / 7 days", and reset.

## Build and test

Requires JDK 17+ and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest   # 23 JVM unit tests for the engine and use cases
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

## Layout

```
com.deanxworld
├── di/            AppContainer (manual DI)
├── domain/        pure Kotlin: model, catalog, engine, seed, repository, usecase
├── data/          Room: entities, DAOs, mappers, WorldRepositoryImpl
└── ui/            MainActivity, theme, debug screen + ViewModel
```

## Engine notes

- The engine skips straight to the next event (a project completing, a 30-day level-up review, or the target time) instead of ticking every day. Catch-up for 7 real days (~19 in-world years) takes ~12 ms at 200 citizens and ~135 ms at 2,000 on a desktop JVM.
- All work and XP math is integer, so `advance(a + b)` gives exactly the same state as `advance(a)` then `advance(b)`. Unit tests check this.
- Randomness comes from a SplitMix64 generator whose state is saved in `world_state`.
