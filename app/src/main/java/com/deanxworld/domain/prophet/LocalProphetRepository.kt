package com.deanxworld.domain.prophet

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.DeterministicRandom
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.CommandIntent
import com.deanxworld.domain.model.ProphetCommand

/**
 * Rule-based, fully offline Prophet. Recognizes three decree families:
 * research ("Research steam power"), build ("Build a sanctuary") and create ("Write a poem about stars").
 */
class LocalProphetRepository : ProphetRepository {

    override suspend fun interpret(text: String, context: ProphetContext): Decree = parse(text)

    fun parse(text: String): Decree {
        val raw = text.trim().trimEnd('.', '!', '?')
        val t = raw.lowercase()
        if (t.isEmpty()) return Decree.Unknown(HELP)
        val words = t.split(Regex("\\s+"))
        val verb = words.first()

        val tech = findTech(t)
        if (verb in RESEARCH_VERBS || (tech != null && verb !in BUILD_VERBS && verb !in CREATE_VERBS)) {
            return if (tech != null) {
                Decree.Research(tech.id, tech.name, "It shall be studied. The people turn their minds to ${tech.name}.")
            } else {
                Decree.Unknown("The people know of no such field yet. Known paths include: ${TechCatalog.nodes.take(4).joinToString { it.name }}…")
            }
        }

        if (verb in CREATE_VERBS || FORMS.any { Regex("\\b$it\\b").containsMatchIn(t) } && verb !in BUILD_VERBS) {
            val form = FORMS.firstOrNull { Regex("\\b$it\\b").containsMatchIn(t) } ?: "poem"
            val topic = Regex("\\babout (.+)$").find(t)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() } ?: "the world"
            return Decree.Create(form, topic, "The Storytellers gather. A $form about $topic will be made.")
        }

        if (verb in BUILD_VERBS) {
            val rest = words.drop(1).dropWhile { it in ARTICLES }.joinToString(" ").trim()
            if (rest.isEmpty()) return Decree.Unknown("Build what, Creator? A sanctuary, a tower, a library?")
            val structure = rest.replaceFirstChar { it.uppercase() }
            return Decree.Build(structure, "It will rise. The Builders begin the $rest.")
        }

        return Decree.Unknown(HELP)
    }

    private fun findTech(t: String) = TechCatalog.nodes
        .filter { t.contains(it.name.lowercase()) || t.contains(it.id.lowercase().replace('_', ' ')) }
        .maxByOrNull { it.name.length }

    override suspend fun brief(digest: DigestSummary, context: ProphetContext): String {
        if (digest.isEmpty) return "Creator, all is calm. The people continue their work."
        val parts = ArrayList<String>()
        parts += "Creator, ${TimeScale.formatWorldSpan(digest.elapsedWorldMs)} have passed in the ${digest.eraName} era."
        if (digest.erasEntered.isNotEmpty()) parts += "We crossed into the ${digest.erasEntered.joinToString(" and ")} era."
        if (digest.techsUnlocked.isNotEmpty()) {
            val names = digest.techsUnlocked
            parts += if (names.size <= 3) "We mastered ${names.joinToString(", ")}." else
                "We mastered ${names.size} disciplines, among them ${names.take(3).joinToString(", ")}."
        }
        if (digest.seeded.isNotEmpty()) parts += "New specialists were born: ${digest.seeded.size} cohort(s)."
        val trials = digest.prototypeSuccesses.size + digest.prototypeFailures.size
        if (trials > 0) {
            parts += "Of $trials prototype trials, ${digest.prototypeSuccesses.size} succeeded; every failure taught us something."
        }
        digest.completedCommands.forEach { parts += "Your decree \"${it.text}\" is fulfilled." }
        digest.activeCommands.forEach { parts += "\"${it.command.text}\" is ${it.progressPct}% along." }
        return parts.joinToString(" ")
    }

    override suspend fun compose(command: ProphetCommand, context: ProphetContext): String {
        val rng = DeterministicRandom(command.id * 7919 + command.createdAtWorldMs)
        fun pick(list: List<String>) = list[rng.nextInt(list.size)]
        return when (command.intent) {
            CommandIntent.CREATE -> {
                val topic = command.subject.substringAfter(" about ", command.subject)
                val known = context.unlockedTechNames.ifEmpty { listOf("first fire") }
                listOf(
                    "${pick(OPENINGS)} $topic,",
                    "we ${pick(VERBS)} you in ${pick(known).lowercase()} and ${pick(known).lowercase()};",
                    "${pick(MIDDLES)},",
                    "and ${pick(CLOSINGS)}.",
                    "",
                    "— the Storytellers, Year ${context.worldYear}",
                ).joinToString("\n")
            }
            CommandIntent.BUILD ->
                "The ${command.subject} stands complete in the ${context.eraName} era, Year ${context.worldYear}. " +
                    "Raised by ${context.population} hands for the Creator, ${pick(DEDICATIONS)}."
            else -> ""
        }
    }

    companion object {
        const val HELP = "I did not understand, Creator. Try \"Research steam power\", \"Build a sanctuary\" or \"Write a poem about the stars\"."

        val RESEARCH_VERBS = setOf("research", "study", "discover", "invent", "develop", "learn", "unlock", "investigate")
        val BUILD_VERBS = setOf("build", "construct", "erect", "raise", "found", "establish")
        val CREATE_VERBS = setOf("write", "compose", "sing", "paint", "tell", "create", "carve", "sculpt", "craft")
        val FORMS = listOf("poem", "song", "story", "hymn", "epic", "painting", "mural", "sculpture", "chronicle", "play")
        private val ARTICLES = setOf("a", "an", "the", "our", "my", "great", "new")

        private val OPENINGS = listOf("O", "Hear us,", "Sing of", "Behold", "We remember")
        private val VERBS = listOf("find", "carry", "honor", "trace", "keep")
        private val MIDDLES = listOf(
            "the kilns glow softly through the night",
            "the sky-watchers mark each patient star",
            "many hands, one quiet purpose",
            "no hunger and no fear, only wonder",
        )
        private val CLOSINGS = listOf(
            "we offer this to the One who watches",
            "tomorrow we will learn a little more",
            "the archive keeps it for all who follow",
            "the work goes on, in harmony",
        )
        private val DEDICATIONS = listOf(
            "in harmony and gratitude",
            "so that every generation may gather here",
            "a promise kept in stone",
        )
    }
}
