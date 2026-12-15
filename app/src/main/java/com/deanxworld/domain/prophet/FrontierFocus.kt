package com.deanxworld.domain.prophet

import com.deanxworld.domain.model.FrontierDiscipline

/**
 * Phase 6B: reads a frontier focus from the Creator's own words, offline. A focus needs a steering
 * verb ("focus on", "prioritize", "unahin", ...) and at least one discipline; "no focus" or
 * "balance the research" clears it. Anything else returns null: no change.
 */
object FrontierFocus {
    private val STEER = Regex(
        "\\b(focus(?:ed|ing)?|prioriti[sz]e|concentrate|emphasi[sz]e|favou?r|lean|steer|double down|pour)\\b|unahin|pagtuunan|tutukan|ituon",
        RegexOption.IGNORE_CASE,
    )
    private val CLEAR = Regex(
        "\\b(no|clear|drop|stop|remove|reset)\\b.{0,20}\\bfocus|\\bbalance(d)? (the )?research|\\bwherever (they|the people) (like|want|choose)",
        RegexOption.IGNORE_CASE,
    )

    fun parse(text: String): List<String>? {
        if (CLEAR.containsMatchIn(text)) return emptyList()
        if (!STEER.containsMatchIn(text)) return null
        val found = disciplinesIn(text)
        return found.ifEmpty { null }
    }

    fun disciplinesIn(text: String): List<String> {
        val t = " " + text.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ") + " "
        return FrontierDiscipline.entries.filter { d -> d.keywords.any { k -> t.contains(k) } }.map { it.name }
    }

    /** Names from Gemini ("Medicine", "AI", "MEDICINE") become discipline names; unknown ones are dropped. */
    fun normalize(raw: List<String>): List<String> = raw.flatMap { r ->
        val k = r.trim()
        FrontierDiscipline.entries.firstOrNull { it.name.equals(k.replace(' ', '_'), true) || it.label.equals(k, true) }?.let { listOf(it.name) }
            ?: disciplinesIn(k)
    }.distinct().take(4)

    fun labels(names: Collection<String>): String = names.mapNotNull { n -> FrontierDiscipline.entries.firstOrNull { it.name == n }?.label }
        .let { if (it.size <= 1) it.joinToString() else it.dropLast(1).joinToString(", ") + " and " + it.last() }
}
