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