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
  - **Beautify** (Phase 5.1: "Beautify the world", "Upgrade the island", "Make the town greener"; Gemini intent `BEAUTIFY`): one island-wide `CONSTRUCTION` project titled `Beautify: the island`, with **no required role**, so every free citizen joins at helper rate alongside Architects at full rate. It never becomes a landmark. Each completed Beautify decree raises the island's **beauty tier** (max 5), which only the World tab reads (see §7.H). Its written work is a civic chronicle naming who helped.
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


## 7. Phase 5: The Pixel-Art Living Island
The World tab shows the civilization as a small pixel-art island, drawn 100% in code. Nothing in it changes the simulation: it is a picture of the real state.

### A. The island
- `IslandGenerator.generate(rngSeed)`: a 160×200 tile map (4 world pixels a tile), deterministic per world. Value-noise elevation with a radial falloff gives deep and shallow water, sand, grass, forest and hills; up to three rivers meander from the hills to the sea.
- `Bake` paints the terrain once into a single bitmap (textured tiles, slope shading, shore foam, plazas, Zen gardens, fields, lawns, roads and bridges). It is drawn with nearest-neighbour filtering (`FilterQuality.None`), so pixels stay crisp at every zoom.
- Atmosphere is drawn live over it: shimmering water, drifting clouds with shadows (they fade as you zoom in), chimney and forge smoke, sparks.

### B. The town grows with technology
`TownPlanner` lays out the Sanctuary in the centre and the four districts (Research Hub, Maker Yards, Knowledge Archive, Prototype Range) around it, linked by roads, then places buildings by what is unlocked:
- Eras 0–1: huts, campfire, dirt paths, standing stones; kilns and forges (smoke); temple and plaza from Masonry.
- Era 2: stone roads and bridges, windmills with fields, a waterwheel, observatory, steam works (steam plumes), university.
- Era 3: power poles and wires, streetlights, modern workshops.
- Era 4: a Computing Hub of glowing cyan server towers; data conduits pulse along roads from Computer Networks.
- Era 5: fusion plant, a coastal launch pad (a rocket lifts off now and then), satellites and aircraft, and a megastructure whose ring rises with its project's progress (with a space-elevator tether once Space Elevator is known).
- A building tech under research shows as scaffolding with a crane; the building appears from the ground up with live progress.

### C. A lived-in world
- Homes line the roads; their number follows population, and they upgrade by tier (hut → cottage → stone house → townhouse → solar house → eco tower) as techs unlock.
- Civic Planners and Architects add parks, fountains, flowers, benches, gardens and tree-lined boulevards; solarpunk, no pollution.
- Dominant style: Minimalist adds a Zen garden by the Sanctuary; Monumental adds obelisks, statues and a Grand Arch.
- Finished Build decrees become permanent landmarks, named after their work's latest title, on a ring around the Sanctuary (positions never move). Their shape (spire, pagoda, dome, pyramid, colonnade) comes from the title. Decrees still being built show as a site with scaffolding.

### D. Citizens: role-based roaming
- `Crowd.plans` gives each citizen their real workplace (assigned project) and a home. `Roaming` then runs a small UI-only state machine per citizen (MOVE, STAY, CHAT), stepped every frame on the main thread; it never touches the simulation.
- Each role has a beat (`Crowd.beatsFor`): Observers explore hills, coastline, riverbanks and forest; Civic Planners, Organizers, Architects and Educators patrol parks, gardens, bridges and cottages; Builders and Makers move between the Maker Yards, workshops and construction sites; Storytellers and Linguists visit monuments, plazas, the campfire and the archive; Engineers and Developers move between workshops, test areas, the Computing Hub and the launch pad; Thinkers and the rest study in the Research Hub and library.
- A citizen with a project alternates a work shift there with one to three errands on their beat; one without a project roams their beat and rests at home now and then.
- Paths: `WalkMap` gives every land tile its next step toward the nearest road (a BFS that never crosses water), and all roads start at the Sanctuary, so a route is off-road path, road tree, off-road path. Short hops in the open go straight.
- When two different roles cross paths they may stop for a 1 to 2 second idea exchange, with a tiny pixel spark (and a bulb up close).
- Zoomed in they work: builders hammer (dust, sparks), makers haul crates, thinkers/storytellers/developers/engineers/scholars show bulb, scroll, code, gear and book icons, observers look about (eye), stewards water the parks. A recent prototype failure puffs smoke over the test stand.

### E. Inspector cards and follow-cam
- Everything placed is tappable: homes, tech facilities, parks, trees, bridges, monuments, sites. `Inspect.card` shows what unlocked it (tech and era), who is there (residents of a home, the team working in a district, builders on a scaffold, keepers by role, or for a decreed landmark the citizens its dedication names), its style influence and its upgrade tier. A decreed landmark's card opens its Gemini-written work.
- A citizen's card shows name, role, level, styles, what they are doing right now (including who they are swapping ideas with) and their assignment, plus a Follow toggle: the camera glides after them and zooms in; panning or zooming yourself stops following.

### F. Day and night
- The time of day follows the world clock (one world day is about 86 real seconds at 1000x), eased between ticks. Dusk adds a warm tint and night a blue dark. After dark home windows light up, campfires, kilns and forges glow, streetlights (Era 3+) pool light, server towers and the fusion plant glow cyan (Era 4+), and the launch pad blinks.

### H. Beautify decrees (Phase 5.1)
- `TownInputs.beautyTier` = completed `Beautify:` projects (capped at 5); `beautifyProjectId` = the one in progress.
- Each tier, permanently: +2 parks; fountain parks at tier 3; +8 gardens; tree-lined boulevards from tier 1 that grow longer each tier; stone roads, stone bridges and a wider plaza from tier 2; lanterns (oil before Electricity) from tier 3; dedication gardens beside every landmark from tier 1.
- While a decree runs, roamers spend 75% of their errands (and the decree team its whole shift) on Beautify jobs on their own beat: Civic Planners plant along roads and in parks, Builders and Architects pave roads, plazas and bridges, Engineers and Developers raise lanterns and fountains, Storytellers dedicate landmarks and monuments. Finished jobs appear as saplings, stone piles, lanterns and garlands in proportion to the project's progress.
- A badge at the top of the World tab shows the decree's progress or the island's tier; inspector cards for parks, trees, gardens, bridges and lights show the tier.

### G. Performance
- Island, town and bake take a few ms on the JVM and run on `Dispatchers.Default`; the town is replanned only when its coarse inputs change. On the phone (120 Hz), frames are about 8 to 10 ms median and 12 ms at the 99th percentile with 300 roamers, with no jank. The 7-day catch-up is unchanged (6–10 ms).

## 8. Phase 5.2: The Conversational Prophet

### A. One conversation instead of a command bar
- The input bar at the bottom of every tab now talks to the Prophet ("Talk to the Prophet…"); its chat icon opens a slide-up sheet over the island with the whole conversation. The Prophet's latest reply shows above the bar; tap it to open the sheet. While waiting: "The Prophet is listening…" with breathing dots. Each Prophet line carries a tiny **Gemini** or **Offline** badge and, when it acted, a label such as "Remodel started".
- Every turn is stored in Room (`prophet_message`, v5). `ChatUseCase` sends the Prophet the last 10 turns plus a compact **live world**: year, season, era, population, role counts, active projects and decrees with percentages, the 6 most skilled citizens and any citizen the Creator named (role, level, what they are doing right now), remodelable buildings (with motif, tier and any remodel in progress), beauty tier, finished works, the last few chronicle lines, open techs and the Creator's `DivinePreference`s.
- The Prophet answers in the Creator's language: English, Filipino/Tagalog or Taglish.

### B. Reply and action in one
- Gemini returns schema-constrained JSON: `reply` (always, in character), `actionType` (CONVERSE, REMODEL, BEAUTIFY, BUILD, RESEARCH, CREATE, REVISE) and optional `targetBuilding`, `motif`, `projectTitle`, `summary`, `structure`, `techId`, `form`, `topic`, `workId`, `critique`, `tasteRules`.
- `GeminiChat.parse` validates the action against the live world: an unknown building, tech or work turns into CONVERSE (the reply still stands); a missing motif is read from the Creator's own words. Taste rules (at most two per turn, only when the Creator states a lasting taste) become `DivinePreference`s.
- CONVERSE starts nothing. Every other action goes through the existing decree path (`IssueCommandUseCase.decree`) or `ReviseUseCase`, so projects, drafting, completion and finished works behave exactly as before.
- **Offline** (`LocalChat`): no network, still warm and in character. It detects English, Tagalog and Taglish; answers status questions ("How is the town doing?", "kumusta ang bayan?") and citizen questions ("Anong ginagawa ni X?") from live data; recognizes remodel ("make the sanctuary a palace", "gawin mong palasyo yung sanctuary"), beautify ("pagandahin ang isla"), build ("magtayo ng …"), research ("pag-aralan ang …"), create ("sumulat ng tula tungkol sa …") and revise phrasing; follows "make it a palace" back to the building last mentioned; and asks a short question when unsure. It never answers with "I did not understand".

### C. REMODEL
- Remodelable: the Prophet's Sanctuary (`SANCTUARY`; "the sanctuary" alone means this one), the Research Hub, the Great Library / Archive, the Maker Yards, and every decreed landmark (`LANDMARK:<projectId>`).
- Motifs: PALACE, GRAND_HALL, SPIRE, ZEN_PAVILION, CITADEL, MODERN_GLASS. A remodel is a `CONSTRUCTION` project titled `Remodel: <building> as a <Motif>` costing 40% of a new building, Builders first and Architects as specialists. It is never a new landmark and never counts as Beautify.
- `building_remodel` (Room v5) stores target key, name, motif, tier, project, command and status. A building's tier is how many of its remodels are done; each completed remodel moves it one tier up (bigger footprint, more trim).
- On the map: while the work runs, the building wears scaffolding, the new motif's gold outline rises from the ground with the project's progress, and a progress bar floats above it; the crew walks to it. When done, `Motifs` draws the new sprite in code. PALACE, for example: marble wings and columns, lit arched windows, gold trim, corner towers with small domes, a great central dome (gold from tier 3) and pennants. Lit arches and windows glow at night. The inspector card shows the motif, tier, progress and crew, or how to ask for a remodel.

### D. Latency (Phase 4's 100–190 s replies)
- Cause, measured on 2026-12-15: `gemini-flash-latest` now resolves to a larger Flash model whose **free tier allows 20 requests a day**. Once spent, every call returned 429 and the app retried 429/503 inside 120–240 s timeouts; the same model also thinks by default before answering.
- Fix: chat uses `gemini-flash-lite-latest` with `thinkingConfig.thinkingLevel = "minimal"` (Gemini 3 models take a level, not `thinkingBudget`; a budget of 0 is rejected with HTTP 400), a short system prompt, at most 500 output tokens, one 1 s retry on 503, and a 12 s cap before the offline Prophet answers. Measured: 1–2 s per reply. A per-day 429 marks that model spent until its quota resets (no retries); finished works try Flash first and fall back to Lite.

## 9. Phase 5.3: Real-World Research, Copy and PDF

### A. Two kinds of research
- **In-world research** stays as it was: "research steam power" opens a `TechCatalog` field for the people (RESEARCH).
- **Real-world work** has two paths, chosen by how the Creator asks:
  - **Commission** (COMMISSION, the default when framed as a job for the people: "have the people research solar water heaters", "write a guide on…", "magpagawa ng ulat tungkol sa…", or "research X" when X is not a tech). It becomes a USER_COMMAND project titled `Commission: <Deliverable> on <topic>` (Thinkers lead; code commissions are software work). When it completes, Gemini writes the full deliverable (report, guide, outline, plan, checklist, summary, tutorial or code) and it is saved as a MARKDOWN work in Projects with versions and Revise, like every other work.
  - **Direct answer** (ANSWER, for a direct question in chat: "how do I measure superheat?", "paano magtipid sa kuryente?"). The Prophet replies in one in-character line, then a second call writes the answer as clean Markdown straight into the chat. Questions about the island stay CONVERSE.
- Offline, both paths still work but say so: the deliverable is a clearly labeled framework (key questions, where to check, next steps), never invented facts.

### B. Roleplay kept apart from the deliverable
- Room v6 (`MIGRATION_5_6`, adds nullable columns only): `artifact.intro` holds the Prophet's short in-character presentation; `content` is the clean deliverable. `prophet_message.title` and `.body` hold a direct answer; `text` is the Prophet's line.
- Deliverable prompts (`GeminiProtocol.DELIVERABLE_RULES`) ask for one `# ` title, `## ` sections, bullets, numbered steps, bold labels and fenced code; no tables, no roleplay, no game references; honest about uncertainty; in the Creator's language.
- Direct answers use Flash-Lite with minimal thinking (about 7 s measured for a 2,500-character answer), 60 s cap, then the offline framework.

### C. Copy and PDF
- **Copy** in the Work Viewer copies the clean work; a small "Copy" on each Prophet reply copies its words; research answers copy their body. A "Copied to clipboard" toast confirms.
- **Save PDF** opens the system save dialog (Storage Access Framework, `CreateDocument("application/pdf")`); **Share** writes the PDF to `cache/pdf/` and opens the share sheet through a `FileProvider` (read-only grant, only that folder, one file kept at a time).
- `ui/export/MarkdownPdf` draws on Android's own `PdfDocument`: A4, 54 pt margins, title with a gold rule, headings kept with their first lines, wrapped paragraphs, bullets (nested), numbered steps, checkboxes, quotes, monospace code panels, page breaks only between lines, "Page n of N" and a footer with the title and world date. `domain/text/Markdown` is the shared parser (pure Kotlin, unit-tested); `ui/export/MarkdownText` draws the same blocks on screen.

## 10. Phase 6A: Emergent Government, Towns and Bridges, Institutional Memory, Generations

Everything here grows out of the world's own state. `CivicPlanner.review` runs with the other planners on every review step, is pure Kotlin, makes no API calls, and is level-triggered: it looks at what the people have now and acts once a threshold is met. A migrated world gets nothing for free; its first reviews after the update propose what it is ready for, one project per review.

### A. Civic works (towns and the Grand Library)
| Work | Ready when | Built by |
|---|---|---|
| Grand Library | Printing (or Writing + Archives) and 12+ techs known | Builders |
| Port Town | 120+ people and Logistics | Builders |
| Tech & University District | Universities and 20+ techs | Builders |
| Residential & Parks | 250+ people and Civic Planning | Builders |
| Capitol | A government exists | Builders |
| Protected Heritage Zone / National Museum | Era 4+, 3+ Civic Planners, 2+ towns | Civic Planners |
- At most two civic works are under way at once. Each is an AUTONOMOUS CONSTRUCTION project titled `Civic: …` at priority 50: above the people's own research, below any decree. It doesn't take a research slot, and decrees can still draft from people doing research.
- Cost: (era + 1) × the construction cost × 3, or 85% of that under the Public Works Act.
- The Grand Library is the existing Knowledge Archive evolving in place, never a second building. Tapping it opens the unified Knowledge Archive.

### B. Government
- A government forms once there are 150+ people and at least one town is established. Its form follows who leads:
  - **Monarchy** (Royal Court, palace motif): the monumental share.
  - **Technocratic Council** (Council Chamber, glass motif): the average of the minimalist and theoretical shares.
  - **Constitutional Republic** (Capitol Hall, grand-hall motif): four times the civic-role share (Organizers, Civic Planners and the like), plus 10 when monumental and minimalist are within 20 points of each other.
- The form is reviewed every 100 years and changes only on a 5-point margin.
- A Republic holds elections every 6 years: a level-weighted draw among the top civic citizens. A Monarch's heir prefers the same family.
- The Seat of Government is its own building. The Sanctuary and its remodels are never touched.
- Decrees go to the leader, who shapes them (`Governance.shape`):
  - a Monarch puts 25% more hands on them;
  - a Council does 10% less work;
  - a Republic puts 10% more hands on them and does 5% less work.
- The Prophet's reply names the leader.
- Every 12 years the government passes a policy that fits its form, and it appears in the Executive Digest. The policies with effects:
  - Apprenticeship Charter: faster catch-up.
  - Research Grants: +3% prototype odds.
  - Public Works Act: civic works cost 15% less.
  - Open Stacks Act: Institutional Memory counts 1.5×.
  - Elders' Counsel: apprentices start higher.

### C. Island
- `TownPlanner.civicTowns` places towns after everything else, in the order they were proposed. Older buildings, roads and landmarks never move, and the terrain is still the `rngSeed`'s alone.
- Each town picks a free 9×7 spot 22–72 tiles from the centre.
  - The Port Town goes by the sea.
  - The Tech District goes where its road truly crosses the river. Civic roads treat river tiles as cheap, so they bridge the river, and every bridge has an inspector card.
- The Heritage Zone marks the first hut, the first windmill and the first monument as protected and adds the National Museum.
- Builders, engineers and thinkers walk to the Library, the Harbor, the Museum and the Seat about one errand in seven. This is UI roaming only; the engine never waits for anyone to arrive.

### D. Institutional Memory
- Every failed prototype is recorded as a lesson by tech and root cause (`lesson`; migration seeds it from past failed trials).
- Once the Grand Library stands, lessons raise later prototypes' odds:
  - per cause: design overreach +2%, skill gap or immaturity +1.5%, chance +0.6%;
  - multiplied by up to 5 lessons overall plus up to 3 on the same tech;
  - Open Stacks ×1.5;
  - capped at +15%.
- A novel prototype (first attempt, no lessons on that tech) is capped at 93%, so it always keeps at least a 7% chance of failure.
- Library access: oral tradition, then Knowledge Archive, then Grand Library. `DIGITAL_CLOUD` is reserved for Phase 6B.

### E. Generations
- Citizens have family names and birth years. Migration gives existing citizens staggered adult ages (18–55) counted back from the current year, never from year 0, so no one retires on the first tick.
- Veterans retire between 65 and 84 (hash-spread per citizen, plus `Longevity.bonusYears`, 0 until Phase 6B).
- On retirement a veteran moves to the Hall of Elders (the `elder` table, paginated 20 at a time) and an apprentice takes their role:
  - starts at 30% of the mentor's level (40% under Elders' Counsel);
  - catches up toward 70% of it at a bounded pace (faster with the Grand Library or the Apprenticeship Charter);
  - inherits the family name half the time.
- Citizen inspector cards show family name, age, mentor and parents. Ids are never reused (`citizenIdHigh`).

### F. Prophet and storage
- The live-world snapshot sent to Gemini gains a compact `civic` block: form, leader, seat, policies, towns, library status, elder count and three notable elders. The local Prophet reads the same facts.
- Room v7 (`MIGRATION_6_7`) is additive:
  - new columns with safe defaults;
  - new tables `government`, `civic_work`, `policy`, `lesson` and `elder`;
  - every citizen, work, chat message and remodel is kept.
- Performance: a 7-day catch-up of a 380-person, year-2083 world runs in 4–10 ms on the JVM.


## 11. Phase 6B: Utilities Grid, Medicine, the Island's AI, Cloud Archive, Frontier Tech, Telemetry

Same rules as §10: pure Kotlin, level-triggered, no API calls in the loop, nothing spawned on migration.

### A. Utilities grid (`engine/Utilities.kt`, `UtilityPlanner`)
- `Grid.status` is O(1): supply (legacy headroom + dam 60 MW + nuclear 250 MW, plus frontier generation gain ≤ +25%) against demand (10 kW per person + facilities, minus frontier efficiency ≤ −35%). Water works the same way (2 m³ per person, water plant 4,000 m³, frontier gain ≤ +30%).
- A migrated world starts with legacy headroom, so there is no brownout on load. When demand passes supply, research slows by the ratio but never below 50% (`MIN_THROTTLE_BP`); `GRID_STRAINED` is logged once per episode, and the dam or nuclear plant is proposed first at priority 60 (above other civic works, below decrees).
- Facilities are `CivicKey`s with `isFacility` (water plant, dam, nuclear plant, Data Center, Teaching Hospital, the island's AI, Cloud Archive): at most two under way, each gated by its techs. The Data Center is the old Computing Hub evolving in place; the dam sits on existing river tiles; terrain stays the `rngSeed`'s.

### B. Institutions, AI and the Cloud Archive
- Research speed from institutions saturates as max·p/(p+half), capped at 3× in all. The island's AI adds +5% prototype odds and 20% less rework, but a novel prototype never succeeds more than 93% (7% failure floor). The Cloud Archive makes the Library's lessons reach every workshop, so citizens stop walking to the Library.

### C. Medicine and life sciences
- Anatomy and the other medicine and utility nodes surface through the normal fog in young and mature worlds. Physician and Life Scientist are new specialists; with Anatomy, up to 2 Thinkers or Civic Planners per review retrain into them (pool kept ≥ 8).
- Longevity is forward-only: medical progress can lengthen lives (≤ +15 years) but never un-retires an elder or moves a past retirement.

### D. Frontier tech tree (`FrontierCatalog`, `FrontierPlanner`)
- `TechNode` is `Core | Frontier`. Once the core tree is done, 12 curated discipline pairs open endless nodes `F:pair:mechanism:depth` (deduplicated by a unique index; at most 2 open at once; cost ramps from the Era 3 base with depth). Effects feed the grid and medicine through saturating, overflow-safe curves, so ceilings are asymptotic and MW never goes negative.
- Only bounded state is loaded (open nodes, the last 5, depths, pair counts, effect points, by SQL GROUP BY), so 200+ breakthroughs cost the same to catch up as 10.
- `frontierFocusTags` steer which pairs are picked (×4 weight). The Prophet sets them through an optional `frontierFocus` field in the Gemini reply or offline keywords (English and Tagalog); "clear" resets them.
- Each node has a local abstract. "Expand full paper" asks Gemini once and caches only real Gemini papers in `frontier_tech_node.paper`; offline it shows an honest local paper marked as written offline. Copy and PDF use the §9 path.

### E. Telemetry and the Prophet
- The Civic tab's Island telemetry card shows power, water, medical index, research pace, institutional memory, AI, archive and frontier, each only once known. The Prophet's world JSON gets a bounded systems summary (< 9 KB).

### F. Storage and checks
- Room v8 (`MIGRATION_7_8`): `world_state.frontierFocusTags TEXT NOT NULL DEFAULT ''` and the `frontier_tech_node` table. Nothing else changes.
- Checks: `Phase6BTest` (JVM), `DeanWorldReplayTest` on the Year 2083 export (no brownout, catch-up < 20 ms), `Migration7To8Test` and a frontier-paper PDF test on the device. 7-day catch-up: about 5 ms on the JVM for the 2083 world and ~80 ms on the phone.

## 12. Phase 7: Emergent Transport, Seaport, Airport, Weather, Festivals, Newspapers and Expeditions

Same rules as §10 and §11: pure Kotlin, level-triggered, no API calls in the loop or catch-up, nothing spawned on migration, terrain stays the `rngSeed`'s, and no existing town, road, bridge or landmark moves. Everything that moves (vehicles, ships, aircraft, rain, fireworks) lives only in the UI layer.

### A. Latent discovery and the transport tree
- 14 new core nodes (80 in all), grouped in the Tech Tree as *Transport & Travel* (`TechCatalog.transportIds`) and *Culture & Weather* (`cultureIds`): Cartwrights → Stone Roads → Electric Trams / Motor Vehicles; Boatbuilding → Navigation → Maritime Engineering; Gliders → Powered Flight → Aviation; Newspapers, Radio, Meteorology, Wind & Solar.
- Prerequisites only, no era ceiling: a mature world sees the entry nodes (Cartwrights, Boatbuilding, Gliders, Newspapers, Meteorology, Wind & Solar) as one-step hypotheses at the next review, and deeper nodes wait for their own parents. Modes emerge in any order: trams need electric motors, not cars; a harbor needs no aircraft. Phase 7 nodes are core nodes, so they come before the open-ended frontier (§11.D) without extra weighting; `frontierFocusTags` still steer the frontier once the core is done.
- Real trial and error: first attempts at Gliders and Powered Flight are capped at 45% and 60% (`TrialResolver.PIONEER_CAP_BP`), so early gliders usually fail to lift; every novel transport prototype keeps the 7% failure floor.

### B. Works and the island (`TransportPlanner`, `TownPlanner.transport`)
- Transport works are `CivicKey`s with `isTransport`: Cart Tracks, Stone Roads, Highways, Tramway, Wooden Dock, Seaport, Airport. Each is gated on its tech and on what exists (tracks need ≥ 2 towns; the dock needs Port Town; the seaport needs the dock; the airport needs Aviation, ≥ 150 people and a town). At most two are under way; they are AUTONOMOUS CONSTRUCTION projects titled `Civic: …`, so they take no research slot.
- `TownPlanner.transport()` runs after every other step. Links form a minimum spanning tree over the Sanctuary, the established towns and the airport, crossing rivers on new link bridges; they are not added to the old road list, so walkers' routes are unchanged. Wild forest makes way; nothing else does.
- The pier grows from Port Town's existing harbor over the shallows toward deep water (5 tiles of planks, 9 of concrete with a crane). The airport takes the best 26×8 open area at least 18 tiles from the heart, avoiding every standing building, road and river; up to 30% may be hill or shallows, which Builders level only when the Airport project is built (`AirportSite.leveled`). Runway, control tower, hangar and apron rise as the project progresses.

### C. Moving traffic (UI only: `island/Traffic.kt`, `TransportDraw.kt`)
- Pools are fixed and capped: ≤ 18 road vehicles (≤ 3 trams), ≤ 6 ships, ≤ 3 aircraft. Carts, carriages, cars, buses and trams follow the link polylines; sailboats, barges and ferries dock at the pier and sail out past the map edge; aircraft park, taxi, roll, climb above the clouds, cruise and land. Headlights glow at night. Tapping one shows its type, route and the tech (and era) it came from.
- No vehicle state is in the simulation, and nothing is saved.

### D. Weather and the grid (`engine/Weather.kt`)
- Weather is a pure function of (seed, day): Clear, Rain or Windy in two-day spells with seasonal odds. The grid uses only a 30-day rolling average that is constant within a review period (`Weather.forGrid`), so split advances stay identical and the MW figures never flap.
- Weather only adds supply: rain lifts the dam by ≤ 15%; Wind & Solar gives 20 MW with a guaranteed 60% floor plus ≤ 40% more from wind and sun. `GRID_STRAINED` is judged on calm-weather supply (`GridStatus.calmStrained`), so good weather can hide a shortage from the throttle but never raises or clears an alert.
- On screen: pooled rain (140 streaks) and wind (24) particles; after rain, Builders, Engineers and Architects walk out to inspect bridges, drains and the dam.

### E. Festivals and the press (`CulturePlanner`, `CultureView`, `BulletinUseCase`)
- Once the people have Gatherings, genuine milestones hold a three-day festival: first flight, a new government, a new era, a major breakthrough, a work's opening, an election, a homecoming, and Founding Day each year. A smaller festival never interrupts a greater one. Citizens gather in the plazas; at night there are pooled fireworks (with Chemistry) or lanterns.
- With Newspapers or Radio, the Chronicle gets a **News** filter: one issue per 30 days, composed deterministically from that period's events by local templates (no API calls). Tapping an issue offers *Read full article (Gemini)*: one Flash-Lite call through the §9 research path, cached permanently in `bulletin_article`; offline it shows an honest local edition that is not cached. Copy and multi-page PDF use the §9 viewer.

### F. Expeditions and their payoffs (`ExpeditionPlanner`)
- With a government, an operational dock or seaport plus Navigation, or an airport plus Aviation, the government may send one expedition at a time (two-year cooldown, about one review in three): sea voyages last 150–300 days, flights 40–100. Randomness is hashed from (seed, day), so catch-up is deterministic.
- Homecomings log to the Chronicle and grant one bounded payoff: a new park flora palette (5 in all), rare minerals (+20% research for 720 days, still under the 3× institutions cap), or a new architectural motif (Coral Stone, Sky Terrace, Tide Dome) that joins the six `REMODEL` motifs without changing existing remodels. Expeditions keep the last 40.

### G. The Prophet, storage and checks
- The Live World Snapshot gains an optional `culture` object (transport, weather, festival, expeditions, new motifs, flora, mineral boost) and `availableMotifs`. A `REMODEL` to a style the people don't know becomes `CONVERSE`, and the local Prophet explains that an expedition might bring it home. All older intents parse unchanged.
- Room v9 (`MIGRATION_8_9`): seven `world_state` columns with safe defaults, plus the `expedition` and `bulletin_article` tables. Nothing else changes.
- Frame budget: the island's unchanging buildings are composited once into a `StaticLayer` bitmap when the town changes. Crowds, lit windows and road tiles go out as batched `drawPoints` (`PixelBatch`). A full Phase 7 frame (390 people, every work, rain, fireworks, at night) costs 1.8 ms p50 / 2.0 ms p95 on the phone's UI thread (`IslandFrameTimeTest`), down from about 20 ms before batching.
- Checks: `Phase7Test` and `Phase7IslandTest` (JVM); `Migration8To9Test` and `IslandFrameTimeTest` on the device. 7-day catch-up: 6 ms on the JVM for a full Phase 7 world, 10 ms for the replayed real world, and ~88 ms on the phone (debug build; it was 81–91 ms before Phase 7).

## 13. Phase 8A: Universal World Interpreter, Visual Blueprint DSL, Additive Terraforming, Free Will

The people now conceive, design and build things nobody decreed. Everything stays deterministic (hash of seed, day and salt; never `s.rng`), offline and bounded.

**A. VisualBlueprint DSL (`domain/creation/VisualBlueprint.kt`).** A creation's look is data, not code: a footprint of 1×1 to 3×3 tiles, one of eight curated palettes (Coral, Jade, Dawn, Slate, Marble, Terracotta, Solar, Moonlit; six colours each) and up to 24 primitives: RECT, ARCH, DOME, SPIRE, CANOPY, WATER_CHANNEL, GREENERY, LIGHT_GRID and ANIMATED_ACCENT (ring, lantern, wind vane, ripple; at most 2 per blueprint). Canvas is `fw*4+4` × `8+fh*10` px. `BlueprintSanitizer` clamps every number into the canvas, snaps unsupported pieces down onto something solid, drops what cannot be grounded, and falls back to a deterministic building (`fallback(key, …)`) for anything malformed. JSON goes through `MiniJson` (strict, ≤ 64 KB, depth ≤ 12, never throws). The island rasterizes a blueprint once into a pixel sprite (`BlueprintRaster`, cached); LIGHT_GRID windows use the lamp colour so they glow at night.

**B. Rule primitives (`Rules.kt`), 1–3 per creation.** GATHERING_HUB (a meeting place; festivals can open there), CUSTOM_TRANSIT_CRAFT (gondola, ferry, sailboat, airship, balloon, cable car; drawn live, ≤ 8 on the island), TERRAIN_SHAPING (reclamation, sea wall, islet, canal, floating platform, eco-park, biome garden), CULTURAL_TRADITION (held yearly in its own month), EMERGENT_PROFESSION (a title shown on citizen cards and passed to the holder's apprentice) and BOUNDED_SYSTEM_MOD (research, power, water, medical). Mods are clamped per rule and in total (`SystemMods.plus`): research never pushes the multiplier past 3×, novel trials keep a ≥ 7% failure floor (`NOVEL_MAX_BP` 9300), power is never negative, the Medical Index never exceeds 100, and grid alerts are unaffected.

**C. WorldSafetyValidator.** Every proposal, local or (in 8B) from the AI mind, passes one gate: (1) benevolence: whole-word and stem lists in English and Filipino, leetspeak and spelled-out letters, nothing hostile, cruel, criminal or polluting; (2) the Sacred Mask: no terraform or renewal may name or reshape the Sanctuary, user landmarks such as "The Sanctuary of Still Light", the Heritage Zone, Seat of Government, Grand Library, pier, seaport, airport, bridges, dam, reactor, water plant or data center (generic lots may be renewed); (3) clamped rules and a sanitized blueprint; (4) the canopy floor: near 26% green the gate adds a roof garden and refuses land-clearing terraform; below 22% it refuses large footprints.

**D. Free-will engine (`FreeWillPlanner`, after the frontier review).** Settle: a finished build rolls for success (82% base, +2.5% per earlier attempt, +3% with architects, capped at 93%); a setback logs its cause and the builders try again at 60% cost. Success commits once: STANDING, mods applied, `mapVisualRevision++`, traditions and professions founded. Culture: professions pass to apprentices; traditions are held yearly. Propose (needs Gatherings and ≥ 20 people; ≤ 2 active; 120-day cooldown; about a third of reviews skipped): `LocalImagination` turns roles, Frontier discoveries (a signature work for a recent breakthrough), space and canopy into one archetype; renewal (`siteKey "LOT:n"`) rebuilds an ordinary house greener and taller, updating its row in place (version + 1). Nothing spawns on migration or on load.

**E. Persistence (Room v10, `MIGRATION_9_10`).** Tables `custom_creation`, `terrain_mod`, `custom_culture_entity` (blueprints and rules as JSON; nullable `originSource`, `inspirationSummary`, `cachedNoteMarkdown` for 8B); world_state gains `mapVisualRevision`, `systemMods`, `canopyPermille`, `lastFreeWillWorldMs`. Writes upsert only changed rows.

**F. On the island (`island/FreeWill.kt`).** `CreationPlacer` runs after every other layer, in proposal order, so a later idea never moves an earlier one. Terrain is additive: patches are painted over the generated map, which never changes. Masks are enforced tile by tile: the Sacred Mask (3–4 tiles around sacred buildings, 6 around the Sanctuary district, the airport + 2, the pier + 2), shipping lanes (a 4-tile deep-water perimeter and the pier approach) and the canopy floor (an unplanted blueprint may not push green below 22%). The island reports its canopy to the engine (`repo.setCanopy`), which steers proposals. A building creation is a scaffold; standing ones are baked into the static layer and only re-bake when `mapVisualRevision` changes. Live per frame: at most 24 accents and 8 craft. Known limit: free will is placed after the civic layer, so founding a brand-new civic district could shift a creation.

**G. Seeing it.** Tapping a creation or terrain project shows its card: Origin "Citizen-Conceived", designers, lineage, discovery and inspiration, rules, completion year, attempts and versions, plus the "Read Story & Design Note" hook for 8B. Citizen cards show invented titles and guild membership. The Prophet's live world carries a bounded `CreationFacts` (counts, latest 3, rising, culture, AI items) to Gemini and the offline Prophet, which answers in English, Filipino and Taglish ("Ano yung bagong naisip ng mga tao?") without taking over decrees.

**H. Budgets measured.** Free will adds 2.6 ms to a 7-real-day catch-up with 150 creations (30.8 vs 28.2 ms on JVM; 7 world days: 0.65 ms). Island frame with 60 creations, 24 terrain projects, 24 accents and 8 craft at night in rain with fireworks: p95 2.09 ms on the phone (budget 4 ms).

## 14. Phase 8B: The Autonomous AI Imagination Mind (Gemini Flash-Lite)

The island's citizens can now dream with a remote mind as well as the local one (§13). The mind is a
guest: everything it proposes goes through the same validator, sanitizer, friction, trial and staging
as a local free-will idea, and the world never waits for it.

### A. Where and when it thinks (`ImaginationUseCase`, `MainViewModel.imaginationLoop`)
- Only while the app is in front (`repeatOnLifecycle(STARTED)`), only online (validated network), one
  thought every 3–5 real minutes (random), never closer than 3 minutes, and never during a chat turn.
- Never from ticks, catch-up, advance or migration: the engine has no network, and the tests assert
  zero calls across a 5-year advance and 20 live ticks.
- A thought is not spent when the people already have two ideas under way (`freeWillHasRoom`).
- The call runs outside the world lock (25 s timeout), so live ticks and chat never wait on it.

### B. Budget (`ImaginationBudget`, `data/imagination/ImaginationPrefs`)
- SharedPreferences `imagination_settings`, no Room change: enabled, daily limit (default 25, 0–60),
  used today, local day key, rest-until, last outcome. The count resets at local midnight.
- Daily-quota 429: rest until local midnight. Other 429/5xx: rest 10 min. Network: rest 5 min. No
  popups; the people's own (local) free will carries on.
- `GeminiImaginationMind` is its own HTTP client with its own rest state. It never touches
  `GeminiProphetRepository`'s exhaustion map, so the Prophet's chat (5.2), research (5.3) and PDFs never
  count toward, and are never blocked by, this budget.

### C. The prompt and the reply (`ImaginationPrompt`)
- System: a benevolent brief (peaceful, uplifting, grounded in the island's real era and breakthroughs;
  no weapons, harm, conquest or real-world brands) plus the JSON schema of a `CreationProposal`.
- User: a compact snapshot (era, year, population, towns, recent breakthroughs, existing creations,
  mood) and 2–3 named citizens as muses. Reply MIME type `application/json`.
- Two safety layers: the prompt, then `CreationProposal.fromJson` → `WorldSafetyValidator` →
  `BlueprintSanitizer` → `FreeWillPlanner.adopt`. Anything malformed, hostile or out of bounds is
  dropped silently (a bad reply still counts as a thought, so a broken model cannot loop).
- Adopted ideas carry `OriginSource.AI_MIND`, real designers (named muses, else a hashed pick), and the
  Chronicle tag `FreeWillPlanner.AI_TAG`, which the Chronicle and Digest show as an "AI" badge.

### D. Story & Design Notes (`CreationNoteUseCase`)
- Inspector button "Read Story & Design Note (Gemini)" on any creation, terrain project or tradition.
- Uses the 5.3 research path (never the thought budget). A Gemini note is cached in
  `cachedNoteMarkdown`; otherwise an honest offline note from the facts is shown, uncached, so the next
  online open can still fetch the real one. Copy and Save PDF use the 5.3 deliverable viewer.

### E. Settings and the Prophet
- Settings card: Pause/Resume, daily-limit slider, "X / N AI thoughts used today", "Trigger 1 Citizen
  Thought Now" (ignores the 3-minute gap, not the budget), last outcome.
- `CreationFacts` (counts + latest 3 AI items) reaches both Prophets, so "Ano yung bagong naisip ng mga
  tao?" and its English and Taglish forms are answered with the AI ideas by name.
- "Reset world" in Settings now needs a typed RESET confirmation (a one-tap reset erased a live world
  during 8B testing; it was restored from the pre-install backup).
