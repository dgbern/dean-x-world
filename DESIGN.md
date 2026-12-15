# Project Design Document: Harmonic Post-Scarcity Civilization Simulator

## 1. Core Concept
A personal Android simulation app where the user acts as the **God** of a post-scarcity virtual civilization. There is no food, no currency, and no evil/conflict. All citizens operate in complete harmony and absolute loyalty. The civilization starts from zero technology and progresses organically to modern/advanced technology (megastructures, research/theses, AI, rockets, spaceships).

## 2. Core Mechanics

### A. Time & Offline Progression (1000x)
- In-world time runs at **1000x** real-world time (`1 real hour ≈ 41.67 in-world days`; `1 real day ≈ 2.74 in-world years`).
- **Offline Calculation:** The app does not need to run in the background. On app launch, calculate `deltaTime = (currentTime - lastSavedTime) * 1000` and fast-forward the simulation deterministically.

### B. The Prophet (Single-Point Bridge)
- The User never interacts directly with regular citizens. All communication passes through **one Prophet**.
- **Inbound:** User gives a high-level command (e.g., "Build a sanctuary", "Develop an AI", "Build a rocket"). The Prophet relays it to the civilization, who autonomously decide *how* to break it down into sub-tasks and execute it.
- **Outbound:** The Prophet aggregates progress and delivers the **Prophet's Executive Digest** whenever the user opens the app (elapsed in-world years, current era, newly seeded roles, experiment results, and active command status).

### C. Population & Controlled Seeding (Role-Synthesis)
- **Starting Population:** 200 generalist seed characters.
- **Zero Bloat / Population Cap:** Population does not grow randomly. New characters are only created via **Need-Based Spawning** up to a strict configurable cap (e.g., 1,000–2,000 max).
- **Role-Synthesis Matrix:** When a project or research permanently requires a new discipline, two existing parent roles seed a new specialist while both parents retain their original roles.
  - Example: `Physicist` + `Engineer` -> `Rocket Scientist`
  - Example: `Mathematician` + `Linguist` -> `AI Architect`
  - Example: `Materials Scientist` + `Architect` -> `Megastructure Builder`
- **Continuous Upskilling:** When near the population cap or for minor advancements, existing specialists level up instead of seeding new characters.

### D. Autonomous Progress (Idle R&D Loop)
- When no direct command from the User is active, the civilization never idles.
- Citizens continuously communicate, cross-pollinate ideas across disciplines, run experiments, unlock nodes in the Tech Tree, and archive knowledge so they are ready for the User's next command.

## 3. World Modifications & Constraints

### A. Attention / Focus Bandwidth (Core Constraint)
- Replaces food and money. Each character has limited focus bandwidth (e.g., **1 active major task or research** at a time).
- Forces the civilization to prioritize tasks, allocate roles efficiently, and seed specialists strategically.

### B. Non-Evil Creative Friction (Design Styles)
- Citizens have distinct approaches without conflict (e.g., *Theoretical* vs. *Experimental*, *Minimalist* vs. *Monumental*).
- Influences how projects are executed and adds flavor to the Prophet's reports.

### C. Trial-and-Error Mechanics (Failures Without Evil)
- Complex experiments and prototypes have a calculated success probability based on current tech level and specialist skill.
- Prototypes can fail (e.g., *Rocket Prototype 1 explodes during static fire*). Failure triggers root-cause analysis, potential seeding of a missing specialist (e.g., *Materials Specialist*), and higher success odds on the next iteration.

## 4. Hybrid AI Architecture
- **100% Local Simulation Engine (0 Tokens):** Time scaling, tech tree, bandwidth allocation, controlled seeding, and trial-and-error run purely in local Kotlin code.
- **Optional Free API Layer (Low Token Usage):** Called *only* when the User chats with the Prophet. Sends a compact JSON state summary + User command; receives a natural-language Prophet response + structured JSON command to trigger in the local engine.

## 5. Phase 3: The Prophet, the Dashboard and the Live World

### A. Decrees (Command Input)
- The user speaks only through the command bar. The Prophet (`ProphetRepository`) interprets each decree; Phase 3 uses `LocalProphetRepository`, a rule-based parser that never touches the network.
- Three decree families:
  - **Research** ("Research steam power", or just a tech name): the tech and every not-yet-unlocked prerequisite are researched at command priority, beyond the 4 autonomous research slots. Fulfilled when the tech unlocks. A tech already known is fulfilled at once.
  - **Build** ("Build a sanctuary"): a `CONSTRUCTION` project, Builders as discipline and Architects as specialists. Cost 1,500 focus-days per era step.
  - **Create** ("Write a poem about the stars"; poem, song, story, hymn, epic, painting, mural, sculpture, chronicle, play): a `CREATIVE` project, Storytellers as discipline and Linguists as specialists. Cost 300 focus-days per era step. On completion the Prophet composes the work (`compose`), stored as the decree's artifact.
  - Anything else gets a gentle "I did not understand" with examples and is recorded as REJECTED.
- **Bandwidth:** decreed projects have priority 100 (autonomous 0) and a team cap of 80 (autonomous 40). The allocator fills them first and also *drafts* matching specialists off autonomous research. One focus per citizen still holds. Measured: a decreed Steam Power arrives about 30% sooner.
- Decrees are stored in `prophet_command`. The techs they target are attached to the world at load, so the engine stays pure and deterministic (`advance(a+b) == advance(a)+advance(b)` holds with decrees active).

### B. The Executive Digest
- Shown on launch when a world week or more has passed (or something notable happened) since the user last closed it. Built from `sim_event` after `world_state.lastDigestWorldMs`: elapsed time, era and eras entered, discoveries, seeded/upskilled specialists, prototype successes and failures with their style-flavored lines, level-ups, and every decree's status. The Prophet speaks a one-paragraph summary (`brief`). "Continue" moves the marker to now; the ⓘ button reopens it.
- The event log is capped at the newest 5,000 events and trials at 1,000, pruned on save, so the database stays small however long the world runs.

### C. The Live World (top-down)
- One Compose `Canvas`, pan and pinch-zoom. Fixed districts: Prophet's Sanctuary (centre), Research Hub, Maker Yards, Prototype Test Area, Knowledge Archive. Each Build decree gets a dashed Construction Site on the outer ring that fills as it progresses.
- Every citizen is a dot colored by role, orbiting the gathering point of the project they are actually assigned to (thinkers' research in the Hub, makers'/builders' research in the Yards, prototypes on the Test Area, creative works at the Sanctuary, idle citizens near the Prophet). The layout is a pure function of the snapshot; each frame only advances the orbit angle.

### D. Navigation
- Bottom tabs: World, Civic (roles by tier, lineage "A + B", levels, styles, who is at work), Projects (active work and the decree log with finished works), Tech Tree (by era with status, prerequisites and specialists), Chronicle (filterable history). The Phase 1/2 Debug Screen sits behind the top-bar gear.

### E. Phase 4 hand-off
- `ProphetRepository` has three calls: `interpret` (decree → Decree), `brief` (digest → speech), `compose` (finished decree → artifact). `ProphetContext` is the compact JSON-able summary for an LLM. A `DivinePreference` table (what the Creator favors, learned from decrees and revisions) is planned for Phase 4.
- Note: in a mature world all 30 techs of Eras 0–2 get unlocked, after which only the Archive and decrees keep citizens busy. New eras are a later phase.

