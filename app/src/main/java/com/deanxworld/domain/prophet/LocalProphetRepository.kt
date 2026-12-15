package com.deanxworld.domain.prophet

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.engine.DeterministicRandom
import com.deanxworld.domain.engine.TimeScale
import com.deanxworld.domain.model.ArtifactFormat
import com.deanxworld.domain.model.CommandIntent

/**
 * Rule-based, fully offline Prophet, and the automatic fallback when the network or the API fails.
 * Recognizes three decree families: research ("Research steam power"), build ("Build a sanctuary")
 * and create ("Write a poem about stars", "Write a program that sorts names").
 */
class LocalProphetRepository : ProphetRepository {

    override suspend fun interpret(text: String, context: ProphetContext): Decree = parse(text)

    fun parse(text: String): Decree {
        val raw = text.trim().trimEnd('.', '!', '?')
        val t = raw.lowercase()
        if (t.isEmpty()) return Decree.Unknown(HELP)
        val words = t.split(Regex("\\s+"))
        val verb = words.first()

        // Phase 5.1: island-wide improvement, checked before research so "improve" stays civic here.
        if (BEAUTIFY.containsMatchIn(t)) {
            return Decree.Beautify("the island", BEAUTIFY_REPLY)
        }

        val form = FORMS.firstOrNull { Regex("\\b$it\\b").containsMatchIn(t) }
        val tech = findTech(t)
        if (verb in RESEARCH_VERBS || (tech != null && form == null && verb !in BUILD_VERBS && verb !in CREATE_VERBS)) {
            return if (tech != null) {
                Decree.Research(tech.id, tech.name, "It shall be studied. The people turn their minds to ${tech.name}.")
            } else {
                Decree.Unknown("The people know of no such field yet. Known paths include: ${TechCatalog.nodes.take(4).joinToString { it.name }}…")
            }
        }

        if (verb in CREATE_VERBS || (form != null && verb !in BUILD_VERBS)) {
            val f = form ?: if (verb == "code" || verb == "program") "program" else "poem"
            val topic = Regex("\\b(?:about|that|to|which|for|on) (.+)$").find(t)?.groupValues?.get(1)?.trim()
                ?.takeIf { it.isNotEmpty() } ?: "the world"
            val who = if (f in CODE_FORMS) "The Software Engineers" else if (f in PROSE_FORMS) "The scholars" else "The Storytellers"
            return Decree.Create(f, topic, "$who gather. A $f about $topic will be made.")
        }

        if (verb in BUILD_VERBS) {
            val rest = words.drop(1).dropWhile { it in ARTICLES }.joinToString(" ").trim()
            if (rest.isEmpty()) return Decree.Unknown("Build what, Creator? A sanctuary, a tower, a library?")
            val structure = rest.replaceFirstChar { it.uppercase() }
            return Decree.Build(structure, "It will rise. The Builders begin the $rest.")
        }

        return Decree.Unknown(HELP)
    }

    private fun findTech(t: String) = techIn(t)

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
        digest.civic.takeLast(3).forEach { parts += "$it." }
        digest.policies.takeLast(2).forEach { parts += "$it." }
        if (digest.retirements.isNotEmpty()) parts += "${digest.retirements.size} veteran(s) retired to the Hall of Elders, each leaving an apprentice."
        digest.completedCommands.forEach { parts += "Your decree \"${it.text}\" is fulfilled." }
        digest.activeCommands.forEach { parts += "\"${it.command.text}\" is ${it.progressPct}% along." }
        return parts.joinToString(" ")
    }

    override suspend fun compose(request: ArtifactRequest): ArtifactDraft {
        val rng = DeterministicRandom(request.commandId * 7919 + request.version * 31L + request.context.worldYear)
        fun pick(list: List<String>) = list[rng.nextInt(list.size)]
        val ctx = request.context
        val team = request.team.take(3).joinToString(", ") { "${it.name} (${it.role}, level ${it.level})" }
            .ifEmpty { "the people" }
        val revised = request.critique?.let { "\n\n(Revised at the Creator's word: \"$it\")" }.orEmpty()
        return when {
            request.format == ArtifactFormat.MARKDOWN -> {
                val topic = request.subject.substringAfter(" on ", request.subject)
                ArtifactDraft(
                    title = "${request.form.replaceFirstChar { it.uppercase() }}: $topic",
                    content = LocalChat.offlineFramework(topic, request.form),
                    format = ArtifactFormat.MARKDOWN, source = SOURCE,
                    intro = "Creator, $team gathered what they could without the wider world. Here is the framework of the ${request.form}; ask for a revision once we are connected again.",
                )
            }
            request.format == ArtifactFormat.CODE -> ArtifactDraft(
                title = "Program: ${request.subject.take(60)}",
                content = buildString {
                    appendLine("// ${request.decreeText}")
                    appendLine("// Written offline by $team, Year ${ctx.worldYear}.")
                    appendLine("// The Prophet could not reach the wider world; this is a sketch to revise.")
                    appendLine("fun main() {")
                    appendLine("    val task = \"${request.subject.replace("\"", "'")}\"")
                    appendLine("    println(\"Working on: \$task\")")
                    appendLine("}")
                }.trimEnd() + revised,
                format = ArtifactFormat.CODE, source = SOURCE,
            )
            request.intent == CommandIntent.RESEARCH || request.form in PROSE_FORMS -> ArtifactDraft(
                title = "On ${request.subject}",
                content = "A ${request.form} from the ${ctx.eraName} era, Year ${ctx.worldYear}.\n\n" +
                    "${request.subject} came from patient work by $team. Their approach was " +
                    "${request.dominantStyle.lowercase()}: ${pick(METHOD_LINES)}. " +
                    "What we learned builds on ${ctx.unlockedTechNames.takeLast(3).joinToString(", ").ifEmpty { "what came before" }}, " +
                    "and opens the way to ${ctx.availableTechNames.take(2).joinToString(" and ").ifEmpty { "new questions" }}." + revised,
                format = ArtifactFormat.PROSE, source = SOURCE,
            )
            request.intent == CommandIntent.BEAUTIFY -> ArtifactDraft(
                title = "The Beautification of the Island, Year ${ctx.worldYear}",
                content = "In the ${ctx.eraName} era, Year ${ctx.worldYear}, the Creator asked that the island be made more beautiful, " +
                    "and every hand answered. The Civic Planners planted parks and trees, the Builders and Architects paved the roads " +
                    "and widened the plazas, the Engineers set lights and fountains along the ways, and the Storytellers dedicated " +
                    "each landmark anew. Among them: $team. We did it ${pick(DEDICATIONS)}." + revised,
                format = ArtifactFormat.PROSE, source = SOURCE,
            )
            request.intent == CommandIntent.BUILD || request.intent == CommandIntent.REMODEL -> ArtifactDraft(
                title = "Dedication of the ${request.subject}",
                content = "The ${request.subject} stands complete in the ${ctx.eraName} era, Year ${ctx.worldYear}. " +
                    "Raised by ${ctx.population} hands for the Creator, ${pick(DEDICATIONS)}. " +
                    "Its builders worked in a ${request.dominantStyle.lowercase()} spirit." + revised,
                format = ArtifactFormat.PROSE, source = SOURCE,
            )
            else -> {
                val topic = request.subject.substringAfter(" about ", request.subject)
                val known = ctx.unlockedTechNames.ifEmpty { listOf("first fire") }
                ArtifactDraft(
                    title = topic.replaceFirstChar { it.uppercase() },
                    content = listOf(
                        "${pick(OPENINGS)} $topic,",
                        "we ${pick(VERBS)} you in ${pick(known).lowercase()} and ${pick(known).lowercase()};",
                        "${pick(MIDDLES)},",
                        "and ${pick(CLOSINGS)}.",
                        "",
                        "— the Storytellers, Year ${ctx.worldYear}",
                    ).joinToString("\n") + revised,
                    format = ArtifactFormat.VERSE, source = SOURCE,
                )
            }
        }
    }

    /** Offline: keep the critique itself, trimmed, as the rule. */
    override suspend fun extractPreferences(critique: String, subject: String, existing: List<String>): List<String> {
        val rule = critique.trim().trimEnd('.', '!').replaceFirstChar { it.uppercase() }.take(140)
        if (rule.length < 4 || existing.any { it.equals(rule, ignoreCase = true) }) return emptyList()
        return listOf(rule)
    }

    companion object {
        fun techIn(t: String) = TechCatalog.nodes
            .filter { t.contains(it.name.lowercase()) || t.contains(it.id.lowercase().replace('_', ' ')) }
            .maxByOrNull { it.name.length }
        const val SOURCE = "LOCAL"
        const val HELP = "I did not understand, Creator. Try \"Research steam power\", \"Build a sanctuary\", " +
            "\"Write a poem about the stars\" or \"Write a program that sorts names\", or \"Beautify the island\"."

        /** "Beautify the world", "Improve the island", "Upgrade the town", "Make the island greener"... */
        val BEAUTIFY = Regex(
            "\\b(beautify|beautification|embellish)\\b|" +
                "\\b(improve|upgrade|renew|refresh|enhance|adorn|green|tidy)\\b.*\\b(world|island|town|city|land|everything|everywhere)\\b|" +
                "\\bmake\\b.*\\b(world|island|town|city)\\b.*\\b(beautiful|prettier|lovelier|greener|nicer|better)\\b",
        )
        const val BEAUTIFY_REPLY = "The whole island answers, Creator. Civic Planners will plant, Builders and Architects will pave, " +
            "Engineers will light the ways and Storytellers will dedicate our landmarks."

        val RESEARCH_VERBS = setOf("research", "study", "discover", "invent", "develop", "learn", "unlock", "investigate")
        val BUILD_VERBS = setOf("build", "construct", "erect", "raise", "found", "establish")
        val CREATE_VERBS = setOf("write", "compose", "sing", "paint", "tell", "create", "carve", "sculpt", "craft", "code", "program")
        val CODE_FORMS = setOf("program", "code", "script", "app", "algorithm", "function")
        val PROSE_FORMS = setOf("thesis", "essay", "treatise", "paper", "report")
        val FORMS = listOf(
            "poem", "song", "story", "hymn", "epic", "painting", "mural", "sculpture", "chronicle", "play",
            "thesis", "essay", "treatise", "paper", "report",
            "program", "code", "script", "app", "algorithm", "function",
        )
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
        private val METHOD_LINES = listOf(
            "models first, then careful trials",
            "many quick experiments, each one teaching the next",
            "small steps, checked twice",
        )
    }
}
