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
        }
        val prompt = "Brief the Creator on what happened while they were away, in 3 to 5 sentences of plain text " +
            "(no lists, no markdown). Lead with the most important change. Facts: $facts World: ${contextJson(c)}"
        return body(prompt, json = false, temperature = 0.7)
    }

    // ---- compose ----

    fun composeBody(r: ArtifactRequest): JSONObject {
        val team = JSONArray().apply { r.team.forEach { put(JSONObject().put("name", it.name).put("role", it.role).put("level", it.level)) } }
        val what = when (r.format) {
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

    fun parseDraft(replyText: String, r: ArtifactRequest): ArtifactDraft {
        val o = JSONObject(stripFences(replyText))
        val content = o.optString("content").trim()
        if (content.length < 10) error("empty work")
        val clean = if (r.format == ArtifactFormat.CODE) stripFences(content) else content
        return ArtifactDraft(o.optString("title").trim().take(120).ifBlank { r.subject }, clean, r.format, SOURCE)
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
