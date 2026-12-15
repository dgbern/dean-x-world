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
- Note: Phase 4 added Eras 3–5 (see §6), so a mature world keeps researching.

## 6. Phase 4: The Gemini Prophet, Real Works, Divine Preferences and Late Eras

### A. Hybrid Prophet
- `ProphetRepository` has four calls: `interpret` (decree → Decree), `brief` (digest → speech), `compose` (finished decree → the actual work) and `extractPreferences` (critique → taste rules).
- `FallbackProphetRepository` tries Gemini (`GeminiProphetRepository`, model `gemini-flash-latest`) and answers with the offline `LocalProphetRepository` on any failure: switched off, no key, no internet, timeout, HTTP error, or a reply that fails validation (for example a tech id that isn't in the catalog). Busy answers (429/503) are retried twice with backoff.
- Timeouts depend on who waits: the decree bar 15 s; digest speech and taste rules 120 s in the background; finished works 240 s in the background.
- The simulation never calls the network. Interpretation happens before the world lock is taken, and finished works are written after the world has moved on (`ArtifactUseCase`), so catch-up stays under 500 ms.
- Every prompt carries a compact JSON world summary (`ProphetContext`): era, year, population, role counts, recent and researchable techs, and the Creator's preferences.

### B. Real works and the revision loop
- When any decree finishes (research, build, create, code), it is marked `PENDING`. A background pass then asks the Prophet once for the work: a thesis for research, a dedication for a building, the poem, story or song itself, or working code for a program. The prompt includes the top contributors (name, role, level) and the team's dominant style (Theoretical/Experimental × Minimalist/Monumental).
- Works are stored as versions in `artifact` and shown in the Projects tab; tap a fulfilled decree to read every version.
- If Gemini is configured but busy, the work is held and retried up to 4 times, a minute or more apart, before the offline draft is accepted. The source (Gemini or Offline) is shown on each version.
- **Revise:** the Creator's critique ("Too simple, make it 5 stanzas and deeper") opens a revision project that uses citizen bandwidth: 40% of the original effort, at decree priority. Only one revision of a work runs at a time. When it completes, the Prophet gets the previous draft plus the critique and writes version n+1.
- New decree forms: "Write a program/script/app/algorithm…" (software work, Thinkers + Software Engineers, shown in the Research Hub) and "Write a thesis/essay/treatise…" (prose).

### C. Divine Preferences
- Each critique is distilled into 1–3 concise, reusable rules (by Gemini; offline, the critique itself is kept). Duplicates are skipped and only the newest 25 stay active. They are listed under "The Creator's taste" in the Projects tab, each with a Forget action (deactivated, not deleted), and are injected into every future prompt.

### D. Eras 3–5
- Era 3, Electrical & Modern Engineering: Electricity, Electric Motors*, Electric Grid*, Telegraphy, Steel Construction*, Internal Combustion*, Modern Physics, Industrial Organization.
- Era 4, Computing, IT & AI: Electronics*, Information Theory, Computing*, Software Engineering, Computer Networks, Robotics*, Machine Learning, Artificial Intelligence*.
- Era 5, Aerospace & Megastructures: Aeronautics*, Rocketry*, Orbital Satellites*, Fusion Power*, Space Habitats*, Interplanetary Society, Megastructures*, Space Elevator*.
- (* = prototype, which rolls for success.) Costs are 15,000 / 30,000 / 60,000 focus-days per tech for Eras 3 / 4 / 5. From genesis the full tree takes about 100 world years; a mature world needs roughly 15, 40 and 35 years per era.
- New specialists: Electrical Engineer (Physicist + Engineer), Software Engineer (Mathematician + Engineer), Systems Engineer (Software Engineer + Electrical Engineer, tier 4), Aerospace Engineer (Mechanical Engineer + Physicist). Existing AI Architect, Rocket Scientist and Megastructure Builder now have techs. Retry specialists: a failed Aeronautics needs a Rocket Scientist, Rocketry an Aerospace Engineer, AI and Space Habitats a Systems Engineer.
- Worlds saved before Phase 4 pick up the new nodes on load: a node whose prerequisites are all known opens as available.

