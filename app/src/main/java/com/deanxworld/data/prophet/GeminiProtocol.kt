package com.deanxworld.data.prophet

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.prophet.ArtifactDraft
import com.deanxworld.domain.prophet.ArtifactRequest
import com.deanxworld.domain.prophet.Decree
import com.deanxworld.domain.prophet.DigestSummary
import com.deanxworld.domain.prophet.LocalProphetRepository
import com.deanxworld.domain.prophet.ProphetContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Prompts and reply parsing for the Gemini generateContent API. Pure (no I/O) so it is unit-tested.
 * Every prompt carries a compact JSON world summary, never the whole database.
 */
object GeminiProtocol {
    const val SOURCE = "GEMINI"

    val PERSONA_TEXT get() = PERSONA

    private const val PERSONA =
        "You are the Prophet, the single voice between the Creator (the user) and a peaceful, post-scarcity " +
            "civilization in a simulation. There is no war, crime, hunger or money; friction is only creative " +
            "(Theoretical vs Experimental, Minimalist vs Monumental) and failures are honest experiments. " +
            "Speak to the user as \"Creator\", warmly and briefly. Never mention being an AI model."

    fun contextJson(c: ProphetContext): JSONObject = JSONObject().apply {
        put("era", c.era)
        put("eraName", c.eraName)
        put("year", c.worldYear)
        put("population", c.population)
        put("roles", JSONObject().apply { c.roleCounts.take(20).forEach { (n, k) -> put(n, k) } })
        put("recentlyKnown", JSONArray(c.unlockedTechNames.takeLast(8)))
        put("researchable", JSONArray(c.availableTechNames.take(8)))
        if (c.preferences.isNotEmpty()) put("creatorPreferences", JSONArray(c.preferences))
    }

    // ---- interpret ----

    fun interpretBody(text: String, c: ProphetContext): JSONObject {
        val techs = JSONArray().apply {
            c.openTechs.forEach { (id, name) -> put(JSONObject().put("id", id).put("name", name)) }
        }
        val prompt = """
            Interpret the Creator's decree for the civilization.
            World: ${contextJson(c)}
            Techs not yet known (pick techId only from these): $techs
            Decree: ${JSONObject.quote(text)}

            Reply with JSON only:
            {"intent": "RESEARCH" | "BUILD" | "CREATE" | "BEAUTIFY" | "UNKNOWN",
             "techId": string or null,      // RESEARCH: one id from the list
             "structure": string or null,   // BUILD: short name, e.g. "Sanctuary"
             "form": string or null,        // CREATE: one word, e.g. poem, song, story, thesis, essay, program
             "topic": string or null,       // CREATE: what it is about, a few words
             "reply": string}               // one or two sentences the Prophet says back
            Use CREATE with form "program" for any request to write code or software.
            Use BEAUTIFY for island-wide civic improvement with no single building, e.g. "Beautify the world",
            "Upgrade the island", "Make the town greener"; its reply should say every role will help.
            Use UNKNOWN (and a gentle reply with examples) if the decree fits none of these.
        """.trimIndent()
        return body(prompt, json = true, temperature = 0.2)
    }

    fun parseDecree(replyText: String): Decree {
        val o = JSONObject(stripFences(replyText))
        val reply = o.optString("reply").ifBlank { "It shall be done, Creator." }.take(400)
        return when (o.optString("intent").uppercase()) {
            "RESEARCH" -> {
                val id = o.optString("techId").uppercase().trim()
                val node = TechCatalog.byId[id] ?: error("unknown techId '$id'")
                Decree.Research(node.id, node.name, reply)
            }
            "BUILD" -> Decree.Build(
                o.optString("structure").trim().take(60).ifBlank { error("no structure") }.replaceFirstChar { it.uppercase() },
                reply,
            )
            "CREATE" -> {
                val form = o.optString("form").lowercase().trim().split(Regex("\\s+")).first().take(20).ifBlank { "poem" }
                val normalized = if (form in setOf("software", "code", "app", "script", "algorithm", "function")) "program" else form
                Decree.Create(normalized, o.optString("topic").trim().take(120).ifBlank { "the world" }, reply)
            }
            "BEAUTIFY" -> Decree.Beautify("the island", reply)
            else -> Decree.Unknown(reply)
        }
    }

    // ---- brief ----

    fun briefBody(d: DigestSummary, c: ProphetContext): JSONObject {
        val facts = JSONObject().apply {
            put("timeAwayDays", d.elapsedWorldMs / 86_400_000L)
            put("era", d.eraName)
            put("erasEntered", JSONArray(d.erasEntered))
            put("discoveries", JSONArray(d.techsUnlocked.take(12)))
            put("newSpecialists", JSONArray(d.seeded.take(6)))
            put("prototypeSuccesses", JSONArray(d.prototypeSuccesses.take(5)))
            put("prototypeFailures", JSONArray(d.prototypeFailures.take(5)))
            put("levelUps", d.levelUps)
            put("decreesFulfilled", JSONArray(d.completedCommands.map { it.text }))
            put("decreesInProgress", JSONArray(d.activeCommands.map { "${it.command.text} (${it.progressPct}%)" }))
            d.government?.let { put("government", it) }
            if (d.civic.isNotEmpty()) put("civicNews", JSONArray(d.civic.takeLast(8)))
            if (d.policies.isNotEmpty()) put("policiesPassed", JSONArray(d.policies.takeLast(4)))
            if (d.retirements.isNotEmpty()) put("retirements", JSONObject().put("count", d.retirements.size).put("examples", JSONArray(d.retirements.takeLast(3))))
        }
        val prompt = "Brief the Creator on what happened while they were away, in 3 to 5 sentences of plain text " +
            "(no lists, no markdown). Lead with the most important change. Facts: $facts World: ${contextJson(c)}"
        return body(prompt, json = false, temperature = 0.7)
    }

    // ---- compose ----

    /** Phase 5.3: the rules for a clean, usable real-world deliverable. */
    const val DELIVERABLE_RULES = "Write the deliverable itself in clean Markdown: one '# ' title line, then '## ' sections, " +
        "'- ' bullet lists, '1. ' numbered steps, **bold labels**, and fenced ``` code blocks (with the language) when code helps. " +
        "No tables, no images, no links you are unsure of. No roleplay, greetings or sign-offs; never mention the Prophet, the Creator, " +
        "citizens, eras or this game. Be accurate, specific and practical for real life; say plainly when something is uncertain, " +
        "varies by place, or may have changed since your knowledge. Write in the language of the request (English, Filipino/Tagalog " +
        "or Taglish) unless it asks for another."

    fun composeBody(r: ArtifactRequest): JSONObject {
        if (r.format == ArtifactFormat.MARKDOWN) return commissionBody(r)
        val team = JSONArray().apply { r.team.forEach { put(JSONObject().put("name", it.name).put("role", it.role).put("level", it.level)) } }
        val what = when (r.format) {
            ArtifactFormat.MARKDOWN -> "a structured Markdown deliverable"
            ArtifactFormat.CODE -> "working, well-commented source code (Kotlin unless the decree names a language) that does what the decree asks; put the code alone in content, no markdown fences"
            ArtifactFormat.VERSE -> "a real ${r.form} in verse, crafted with care"
            ArtifactFormat.PROSE -> if (r.form == "thesis") "a short scholarly thesis (300–500 words) explaining ${r.subject} as this civilization understands it in its era"
            else "a real ${r.form}"
        }
        val prompt = buildString {
            appendLine("The civilization has finished a decree and must deliver the actual work to the Creator.")
            appendLine("Decree: ${JSONObject.quote(r.decreeText)}")
            appendLine("Subject: ${JSONObject.quote(r.subject)}")
            appendLine("Write: $what.")
            appendLine("Made by (top contributors): $team")
            appendLine("Their dominant working style: ${r.dominantStyle}. Let it color the work subtly.")
            appendLine("World: ${contextJson(r.context)}")
            if (r.context.preferences.isNotEmpty()) {
                appendLine("The Creator's known preferences (follow them): ${JSONArray(r.context.preferences)}")
            }
            if (r.previousDraft != null) {
                appendLine("This is version ${r.version}. Previous draft:")
                appendLine(r.previousDraft.take(6000))
                appendLine("The Creator's critique, which this version must fully address: ${JSONObject.quote(r.critique ?: "")}")
            }
            appendLine("Reply with JSON only: {\"title\": string, \"content\": string}")
        }
        return body(prompt, json = true, temperature = 0.9)
    }

    /** Phase 5.3: a commissioned real-world deliverable: clean content, and the Prophet's intro kept apart. */
    fun commissionBody(r: ArtifactRequest): JSONObject {
        val team = r.team.take(3).joinToString(", ") { "${it.name} (${it.role})" }.ifEmpty { "the people" }
        val prompt = buildString {
            appendLine("The Creator commissioned real-world work from the people. Deliver it now.")
            appendLine("Request, in the Creator's words: ${JSONObject.quote(r.decreeText)}")
            appendLine("Deliverable: ${r.form} on ${JSONObject.quote(r.subject.substringAfter(" on ", r.subject))}")
            appendLine("content: $DELIVERABLE_RULES A full ${r.form}: thorough but tight, usually 500-1500 words; code when the request needs code.")
            appendLine("intro: 1-2 warm sentences in your Prophet voice presenting the work and crediting $team. This is the only place for roleplay.")
            if (r.context.preferences.isNotEmpty()) appendLine("The Creator's known preferences (follow them where they fit): ${JSONArray(r.context.preferences)}")
            if (r.previousDraft != null) {
                appendLine("This is version ${r.version}. Previous content:")
                appendLine(r.previousDraft.take(12000))
                appendLine("The Creator's critique, which this version must fully address: ${JSONObject.quote(r.critique ?: "")}")
            }
            appendLine("Reply with JSON only: {\"title\": string, \"intro\": string, \"content\": string}")
        }
        return body(prompt, json = true, temperature = 0.4).also {
            it.getJSONObject("generationConfig").put("maxOutputTokens", 8192)
        }
    }

    fun parseDraft(replyText: String, r: ArtifactRequest): ArtifactDraft {
        val o = JSONObject(stripFences(replyText))
        val content = o.optString("content").trim()
        if (content.length < 10) error("empty work")
        val clean = if (r.format == ArtifactFormat.CODE) stripFences(content) else content
        val title = o.optString("title").trim().removePrefix("# ").take(120).ifBlank { r.subject }
        val intro = o.optString("intro").trim().takeIf { r.format == ArtifactFormat.MARKDOWN && it.isNotEmpty() && it != "null" }?.take(600)
        return ArtifactDraft(title, clean, r.format, SOURCE, intro)
    }

    // ---- preferences ----

    fun preferencesBody(critique: String, subject: String, existing: List<String>): JSONObject {
        val prompt = "The Creator gave this feedback on a work about ${JSONObject.quote(subject)}: ${JSONObject.quote(critique)}\n" +
            "Extract 1 to 3 concise, reusable taste rules (each under 15 words, imperative, general enough to apply " +
            "to future works, e.g. \"Prefer five-stanza poems with deeper imagery\"). Skip anything only about this one work. " +
            "Do not repeat these existing rules: ${JSONArray(existing)}\n" +
            "Reply with JSON only: {\"rules\": [string]}"
        return body(prompt, json = true, temperature = 0.2)
    }

    fun parseRules(replyText: String): List<String> {
        val arr = JSONObject(stripFences(replyText)).optJSONArray("rules") ?: return emptyList()
        return (0 until arr.length()).map { arr.optString(it).trim() }.filter { it.isNotEmpty() }
    }

    // ---- envelope ----

    fun body(prompt: String, json: Boolean, temperature: Double): JSONObject = JSONObject().apply {
        put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", PERSONA))))
        put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        put("generationConfig", JSONObject().apply {
            put("temperature", temperature)
            if (json) put("responseMimeType", "application/json")
        })
    }

    /** The reply's text, skipping thought parts. Throws when the reply was blocked or empty. */
    fun replyText(responseJson: String): String {
        val o = JSONObject(responseJson)
        o.optJSONObject("error")?.let { error("API error: ${it.optString("message").take(160)}") }
        val cands = o.optJSONArray("candidates")
        if (cands == null || cands.length() == 0) {
            error("no answer (${o.optJSONObject("promptFeedback")?.optString("blockReason") ?: "empty"})")
        }
        val parts = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: error("no content")
        val text = buildString {
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (!p.optBoolean("thought", false)) append(p.optString("text"))
            }
        }.trim()
        if (text.isEmpty()) error("empty answer")
        return text
    }

    fun stripFences(s: String): String {
        val t = s.trim()
        if (!t.startsWith("```")) return t
        return t.substringAfter('\n').substringBeforeLast("```").trim()
    }

    /** Local parser keeps its code forms in sync with Gemini's normalization. */
    val codeForms: Set<String> get() = LocalProphetRepository.CODE_FORMS
}

/**
 * Phase 5.2: the conversational Prophet. One request per Creator message: the persona and live
 * world go in the system instruction, the last turns go in as real chat turns, and the reply is
 * schema-constrained JSON so an action is never lost in prose.
 */
object GeminiChat {
    val ACTIONS = listOf("CONVERSE", "REMODEL", "BEAUTIFY", "BUILD", "RESEARCH", "CREATE", "REVISE", "COMMISSION", "ANSWER")
    val DELIVERABLES = listOf("report", "guide", "outline", "plan", "checklist", "summary", "tutorial", "code")

    fun worldJson(w: com.deanxworld.domain.prophet.LiveWorld): JSONObject = JSONObject().apply {
        val c = w.context
        put("year", c.worldYear); put("season", w.season); put("era", c.eraName); put("population", c.population)
        put("beautyTier", w.beautyTier)
        put("roles", JSONObject().apply { c.roleCounts.take(12).forEach { (n, k) -> put(n, k) } })
        put("activeProjects", JSONArray(w.activeProjects.take(10)))
        put("activeDecrees", JSONArray(w.activeDecrees.take(6)))
        put("recentlyKnownTechs", JSONArray(c.unlockedTechNames.takeLast(6)))
        put("researchableTechs", JSONArray().apply { c.openTechs.take(14).forEach { (id, n) -> put(JSONObject().put("id", id).put("name", n)) } })
        fun cit(f: com.deanxworld.domain.prophet.CitizenFact) =
            JSONObject().put("name", f.name).put("role", f.role).put("level", f.level).put("doing", f.doing).put("style", f.style)
        put("notableCitizens", JSONArray().apply { w.notable.take(6).forEach { put(cit(it)) } })
        if (w.mentioned.isNotEmpty()) put("citizensNamedByCreator", JSONArray().apply { w.mentioned.take(5).forEach { put(cit(it)) } })
        put("buildings", JSONArray().apply {
            w.buildings.forEach { b ->
                put(JSONObject().put("key", b.key).put("name", b.name).apply {
                    b.motif?.let { put("motif", it.name).put("tier", b.tier) }
                    b.remodeling?.let { (m, p) -> put("remodelingInto", m.name).put("remodelPct", p) }
                })
            }
        })
        put("finishedWorks", JSONArray().apply { w.works.take(8).forEach { put(JSONObject().put("id", it.commandId).put("title", it.title).put("kind", it.kind)) } })
        put("recentEvents", JSONArray(w.recentEvents.takeLast(5)))
        if (c.preferences.isNotEmpty()) put("creatorPreferences", JSONArray(c.preferences.take(10)))
        w.civic?.let { v ->
            put("civic", JSONObject().apply {
                v.government?.let { put("government", it) }
                v.leader?.let { put("leader", it) }
                v.seat?.let { put("seatOfGovernment", it) }
                if (v.policies.isNotEmpty()) put("policies", JSONArray(v.policies))
                if (v.towns.isNotEmpty()) put("towns", JSONArray(v.towns))
                put("library", v.library)
                if (v.elderCount > 0) put("hallOfElders", JSONObject().put("count", v.elderCount).put("notable", JSONArray(v.elders)))
            })
        }
        put("availableMotifs", JSONArray(w.motifs.map { it.name }))
        w.culture?.let { v ->
            put("culture", JSONObject().apply {
                if (v.transport.isNotEmpty()) put("transport", JSONArray(v.transport))
                if (v.transportTechs.isNotEmpty()) put("transportKnown", JSONArray(v.transportTechs))
                v.weather?.let { put("weather", it) }
                v.festival?.let { put("festival", it) }
                v.expeditionUnderway?.let { put("expeditionUnderway", it) }
                if (v.expeditionsReturned.isNotEmpty()) put("expeditionsReturned", JSONArray(v.expeditionsReturned))
                if (v.newMotifs.isNotEmpty()) put("stylesFromAbroad", JSONArray(v.newMotifs))
                if (v.parkFlora.isNotEmpty()) put("parkFlora", JSONArray(v.parkFlora))
                if (v.mineralBoost) put("rareMinerals", "speeding research")
            })
        }
        w.creations?.let { v ->
            put("peoplesCreations", JSONObject().apply {
                put("standing", v.standing)
                put("underway", v.building)
                put("terrainShaped", v.terrainShaped)
                put("traditionsAndTitles", v.traditions)
                if (v.latest.isNotEmpty()) put("latest", JSONArray(v.latest))
                if (v.underway.isNotEmpty()) put("rising", JSONArray(v.underway))
                if (v.culture.isNotEmpty()) put("inventedCulture", JSONArray(v.culture))
                if (v.aiCount > 0) put("fromImagination", JSONObject().put("count", v.aiCount).put("latest", JSONArray(v.latestAi)))
            })
        }
        w.systems?.let { v ->
            put("systems", JSONObject().apply {
                v.power?.let { put("power", it) }
                v.water?.let { put("waterCooling", it) }
                v.compute?.let { put("compute", it) }
                v.medicine?.let { put("medicine", it) }
                v.ai?.let { put("islandAI", it) }
                v.archive?.let { put("cloudArchive", it) }
                v.researchPace?.let { put("researchPace", it) }
                v.frontier?.let { f ->
                    put("researchFrontier", JSONObject().apply {
                        put("breakthroughs", f.total)
                        if (f.byDiscipline.isNotEmpty()) put("byDiscipline", JSONObject(f.byDiscipline as Map<*, *>))
                        f.activeHypothesis?.let { put("activeHypothesis", it) }
                        if (f.recentBreakthroughs.isNotEmpty()) put("recent", JSONArray(f.recentBreakthroughs.take(5)))
                        if (f.focus.isNotEmpty()) put("creatorFocus", JSONArray(f.focus))
                    })
                }
            })
        }
    }

    private const val RULES = """
Talk with the Creator naturally, like a wise, warm friend: 1-3 short sentences. Use only the live facts below; never invent numbers or names.
Reply in the Creator's language: English, Filipino/Tagalog, or Taglish (mixed), matching their mix. Call them "Creator" (or "Lumikha" in Tagalog).
Choose actionType:
- CONVERSE: questions, status, brainstorming, small talk, or a short clarifying question when the wish is genuinely unclear. No project starts.
- REMODEL: rebuild an existing building in a motif. targetBuilding = its key from buildings; motif = one of availableMotifs (styles not listed there are unknown to the people: CONVERSE and say so). "The sanctuary" alone means key SANCTUARY (the Prophet's Sanctuary); a landmark only when named. If the motif or building is unclear, CONVERSE and ask.
- BEAUTIFY: improve the whole island/world/town, no single building, only when the Creator clearly means everywhere.
- BUILD: a new structure (structure = short name).
- RESEARCH: the people study an in-world field (techId = an id from researchableTechs). Only for those techs.
- CREATE: an artistic work (form = one word like poem, song, story, essay, program; topic = a few words).
- COMMISSION: the Creator wants the people, as a project, to research a REAL-WORLD topic or produce a practical deliverable ("have the people research...", "commission a report/guide/outline/plan/code on...", "magpagawa ng report tungkol sa..."). deliverable = report, guide, outline, plan, checklist, summary, tutorial or code; topic = the real-world subject in a few words.
- ANSWER: the Creator asks you directly for real-world knowledge that needs a substantive, structured answer now (explain, how to, compare, summarize, give me steps, quick guide, "paano...", "ano ang..."). reply = ONE short in-character sentence presenting it (the full answer is written separately); topic = the question in a few words. Questions about the island or its people are CONVERSE.
- REVISE: change a finished work (workId = its id; critique = what to change).
When you act, say warmly in the reply that the people begin now; if civic.leader exists, say you carry the word to them by title (the people's own government carries it out).
frontierFocus: only when the Creator asks the people to focus or prioritize research fields, the field names (Materials, Civil, AI, Medicine, Thermodynamics, Computing, Nuclear, Biology, Water, Robotics, Manufacturing, Energy, Aerospace); [] when they ask to drop the focus; otherwise omit. It can go with any actionType.
The Prophet's Sanctuary is yours; the government sits in its own seat (civic.seatOfGovernment). tasteRules: only when the Creator states a lasting taste (e.g. "I love gold trim"), as short imperative rules; otherwise empty.
"""

    fun body(r: com.deanxworld.domain.prophet.ChatRequest): JSONObject = JSONObject().apply {
        val sys = GeminiProtocol.PERSONA_TEXT + "\n" + RULES.trim() + "\nLive world: " + worldJson(r.world)
        put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
        val contents = JSONArray()
        // The API wants turns to alternate, starting with the user.
        val turns = r.history.takeLast(10).dropWhile { !it.fromCreator }
        var lastRole = ""
        for (t in turns + com.deanxworld.domain.prophet.ChatTurn(true, r.text)) {
            val role = if (t.fromCreator) "user" else "model"
            if (role == lastRole) {
                val prev = contents.getJSONObject(contents.length() - 1).getJSONArray("parts").getJSONObject(0)
                prev.put("text", prev.getString("text") + "\n" + t.text)
            } else {
                contents.put(JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", t.text))))
            }
            lastRole = role
        }
        put("contents", contents)
        put("generationConfig", JSONObject().apply {
            put("temperature", 0.7)
            put("maxOutputTokens", 500)
            put("responseMimeType", "application/json")
            put("responseSchema", schema())
            // Chat must feel instant: Gemini 3 models take a thinking level, not a budget.
            put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal"))
        })
    }

    private fun schema(): JSONObject {
        fun str(nullable: Boolean = true) = JSONObject().put("type", "STRING").put("nullable", nullable)
        return JSONObject().put("type", "OBJECT").put("properties", JSONObject().apply {
            put("reply", str(false))
            put("actionType", JSONObject().put("type", "STRING").put("enum", JSONArray(ACTIONS)))
            for (f in listOf("targetBuilding", "motif", "projectTitle", "summary", "structure", "techId", "form", "topic", "critique", "deliverable")) put(f, str())
            put("workId", JSONObject().put("type", "INTEGER").put("nullable", true))
            put("tasteRules", JSONObject().put("type", "ARRAY").put("items", JSONObject().put("type", "STRING")))
            // Phase 6B: optional and additive; older replies without it parse exactly as before.
            put("frontierFocus", JSONObject().put("type", "ARRAY").put("nullable", true).put("items", JSONObject().put("type", "STRING")))
        }).put("required", JSONArray(listOf("reply", "actionType")))
    }

    /**
     * Turns Gemini's JSON into a reply and a safe action. An action that names something that
     * doesn't exist becomes CONVERSE (the reply still stands); a missing motif is read from the
     * Creator's own words when it can be.
     */
    fun parse(replyText: String, r: com.deanxworld.domain.prophet.ChatRequest): com.deanxworld.domain.prophet.ChatReply {
        val o = JSONObject(GeminiProtocol.stripFences(replyText))
        val reply = o.optString("reply").trim().ifBlank { error("empty reply") }.take(900)
        fun opt(k: String) = o.optString(k).takeIf { !o.isNull(k) && it.isNotBlank() && it != "null" }?.trim()
        val w = r.world
        val action: com.deanxworld.domain.prophet.ChatAction = when (o.optString("actionType").uppercase()) {
            "REMODEL" -> {
                val key = opt("targetBuilding")
                val b = w.buildings.firstOrNull { it.key.equals(key, true) }
                    ?: key?.let { com.deanxworld.domain.prophet.LocalChat.buildingIn(it, w.buildings) }
                    ?: com.deanxworld.domain.prophet.LocalChat.buildingIn(r.text, w.buildings)
                val m = (opt("motif")?.let { s -> com.deanxworld.domain.model.Motif.entries.firstOrNull { it.name.equals(s.replace(' ', '_'), true) } }
                    ?: com.deanxworld.domain.prophet.LocalChat.motifIn(r.text))?.takeIf { it in w.motifs }
                if (b == null || m == null || b.remodeling != null) com.deanxworld.domain.prophet.ChatAction.Converse
                else com.deanxworld.domain.prophet.ChatAction.Remodel(b.key, b.name, m, opt("projectTitle")?.take(80))
            }
            "BEAUTIFY" -> com.deanxworld.domain.prophet.ChatAction.Beautify
            "BUILD" -> opt("structure")?.let { com.deanxworld.domain.prophet.ChatAction.Build(it.take(60).replaceFirstChar { c -> c.uppercase() }) }
                ?: opt("projectTitle")?.let { com.deanxworld.domain.prophet.ChatAction.Build(it.take(60)) }
                ?: com.deanxworld.domain.prophet.ChatAction.Converse
            "RESEARCH" -> {
                val id = opt("techId")?.uppercase()
                val node = TechCatalog.byId[id] ?: TechCatalog.nodes.firstOrNull { it.name.equals(opt("techId") ?: "", true) }
                if (node == null || w.context.openTechs.none { it.first == node.id }) com.deanxworld.domain.prophet.ChatAction.Converse
                else com.deanxworld.domain.prophet.ChatAction.Research(node.id, node.name)
            }
            "CREATE" -> {
                val form = (opt("form") ?: "poem").lowercase().split(Regex("\\s+")).first().take(20)
                val normalized = if (form in setOf("software", "code", "app", "script", "algorithm", "function")) "program" else form
                com.deanxworld.domain.prophet.ChatAction.Create(normalized, (opt("topic") ?: "the world").take(120))
            }
            "REVISE" -> {
                val id = if (o.has("workId") && !o.isNull("workId")) o.optLong("workId") else null
                val work = w.works.firstOrNull { it.commandId == id }
                if (work == null) com.deanxworld.domain.prophet.ChatAction.Converse
                else com.deanxworld.domain.prophet.ChatAction.Revise(work.commandId, (opt("critique") ?: r.text).take(400))
            }
            "COMMISSION" -> {
                val d = opt("deliverable")?.lowercase()?.let { s -> DELIVERABLES.firstOrNull { s.contains(it) } ?: if (s.contains("program") || s.contains("script")) "code" else null } ?: "report"
                val topic = opt("topic") ?: opt("projectTitle")
                if (topic == null) com.deanxworld.domain.prophet.ChatAction.Converse
                else com.deanxworld.domain.prophet.ChatAction.Commission(d, topic.take(120))
            }
            "ANSWER" -> com.deanxworld.domain.prophet.ChatAction.Answer((opt("topic") ?: r.text).take(160))
            else -> com.deanxworld.domain.prophet.ChatAction.Converse
        }
        val rules = o.optJSONArray("tasteRules")?.let { a -> (0 until a.length()).map { a.optString(it).trim() } }
            .orEmpty().filter { it.length in 4..140 }.take(2)
        val focus = if (o.has("frontierFocus") && !o.isNull("frontierFocus")) o.optJSONArray("frontierFocus")?.let { a ->
            com.deanxworld.domain.prophet.FrontierFocus.normalize((0 until a.length()).map { a.optString(it) })
                .takeIf { it.isNotEmpty() || a.length() == 0 }
        } else null
        return com.deanxworld.domain.prophet.ChatReply(reply, action, rules, opt("summary")?.take(200), GeminiProtocol.SOURCE, focus)
    }
}

/** Phase 5.3: a direct real-world answer, written as a clean Markdown deliverable (plain text, not JSON). */
object GeminiResearch {
    fun body(r: com.deanxworld.domain.prophet.ResearchRequest): JSONObject = JSONObject().apply {
        val sys = "You are a careful, practical research assistant. " + GeminiProtocol.DELIVERABLE_RULES +
            " Keep it focused: usually 250-900 words, longer only when the request needs it."
        put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
        val prompt = buildString {
            val recent = r.history.takeLast(4)
            if (recent.isNotEmpty()) {
                appendLine("Recent conversation, for context only:")
                recent.forEach { appendLine((if (it.fromCreator) "User: " else "Assistant: ") + it.text.take(400)) }
                appendLine()
            }
            appendLine("Request: ${r.question}")
            if (r.preferences.isNotEmpty()) appendLine("The user's standing preferences (follow where relevant): ${JSONArray(r.preferences)}")
        }
        put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
        put("generationConfig", JSONObject().apply {
            put("temperature", 0.4)
            put("maxOutputTokens", 8192)
            put("thinkingConfig", JSONObject().put("thinkingLevel", "minimal"))
        })
    }

    fun parse(text: String, r: com.deanxworld.domain.prophet.ResearchRequest): com.deanxworld.domain.prophet.ResearchAnswer {
        var body = text.trim()
        // A whole answer wrapped in one ```markdown fence is unwrapped; inner code fences stay.
        Regex("^```(?:markdown|md)?\\s*\n([\\s\\S]*?)\n```\\s*$").find(body)?.let { body = it.groupValues[1].trim() }
        if (body.length < 20) error("empty answer")
        val first = body.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val title = if (first.startsWith("# ")) first.removePrefix("# ").trim() else r.topic.replaceFirstChar { it.uppercase() }
        if (!first.startsWith("# ")) body = "# $title\n\n$body"
        return com.deanxworld.domain.prophet.ResearchAnswer(title.take(120), body, GeminiProtocol.SOURCE)
    }
}
