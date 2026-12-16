package com.deanxworld.domain.prophet

import com.deanxworld.domain.catalog.TechCatalog
import com.deanxworld.domain.model.Motif

/**
 * Phase 5.2: the offline Prophet's side of the conversation. Rule-based, no network, warm and in
 * character. Speaks English, Filipino/Tagalog or Taglish to match the Creator, answers status and
 * citizen questions from the live world, recognizes remodel, beautify, build, research, create and
 * revise phrasing in both languages, and asks a short question when it is genuinely unsure.
 */
object LocalChat {
    const val SOURCE = "LOCAL"

    enum class Lang { EN, TL, TAGLISH }

    private val TL_WORDS = setOf(
        "ang", "ng", "mga", "sa", "si", "ni", "mo", "ko", "ka", "po", "yung", "iyong", "gawin", "gawing", "ano", "anong",
        "paano", "kumusta", "kamusta", "naman", "ba", "siya", "nila", "natin", "tayo", "ito", "iyan", "yan", "dito", "saan",
        "sino", "bakit", "magtayo", "itayo", "pagandahin", "palasyo", "salamat", "opo", "oo", "hindi", "lang", "din", "rin",
        "maganda", "ganda", "ginagawa", "nangyayari", "ngayon", "gusto", "pakigawa", "pls", "nyo", "niyo", "kayo", "akin",
        "nga", "pa", "mas", "kaysa", "lahat", "isla", "bayan", "mundo", "parang", "katulad", "aralin", "pag-aralan",
    )
    private val EN_WORDS = setOf(
        "the", "is", "are", "what", "how", "make", "build", "please", "with", "of", "and", "to", "look", "like", "improve",
        "doing", "into", "a", "an", "it", "town", "island", "world", "can", "you", "this", "that", "turn", "upgrade",
    )

    fun language(text: String): Lang {
        val words = tokens(text)
        val tl = words.count { it in TL_WORDS }
        val en = words.count { it in EN_WORDS }
        return when {
            tl == 0 -> Lang.EN
            en == 0 || tl >= en * 2 -> Lang.TL
            else -> Lang.TAGLISH
        }
    }

    private fun tokens(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{N}'-]+")).filter { it.isNotEmpty() }

    // ---- motifs and buildings ----

    private val MOTIF_WORDS: List<Pair<Motif, List<String>>> = listOf(
        Motif.MODERN_GLASS to listOf("glass", "modern", "futuristic", "salamin", "moderno", "sleek", "high-tech"),
        Motif.ZEN_PAVILION to listOf("zen", "pavilion", "pagoda", "tranquil", "payapa", "tahimik", "japanese"),
        Motif.CITADEL to listOf("citadel", "fortress", "fort", "castle", "kuta", "moog", "kastilyo", "stronghold"),
        Motif.SPIRE to listOf("spire", "tower", "tore", "tall", "matayog", "matangkad", "needle", "cathedral"),
        Motif.GRAND_HALL to listOf("grand hall", "great hall", "hall", "bulwagan", "colonnade", "forum", "basilica"),
        Motif.PALACE to listOf("palace", "palasyo", "palacio", "royal", "regal", "majestic", "marangya", "mansion", "maharlika"),
        // Phase 7: styles an expedition can bring home
        Motif.CORAL_STONE to listOf("coral stone", "coral", "korales", "seashell"),
        Motif.SKY_TERRACE to listOf("sky terrace", "terrace", "terraced", "hanging garden", "terasa"),
        Motif.TIDE_DOME to listOf("tide dome", "dome", "domed", "simboryo", "kupula"),
    )

    fun motifIn(text: String): Motif? {
        val t = " " + text.lowercase() + " "
        // The last motif named wins ("not a spire, a palace").
        var best: Motif? = null
        var at = -1
        for ((m, words) in MOTIF_WORDS) for (w in words) {
            val i = Regex("(?<![\\p{L}])" + Regex.escape(w) + "(?![\\p{L}])").findAll(t).lastOrNull()?.range?.first ?: continue
            if (i > at) { at = i; best = m }
        }
        return best
    }

    /** The building the Creator means: the longest matching name or alias wins. */
    fun buildingIn(text: String, buildings: List<BuildingFact>): BuildingFact? {
        val t = text.lowercase()
        var best: BuildingFact? = null
        var len = 0
        for (b in buildings) for (n in listOf(b.name.lowercase().removePrefix("the ")) + b.aliases) {
            if (n.length >= 3 && Regex("(?<![\\p{L}])" + Regex.escape(n) + "(?![\\p{L}])").containsMatchIn(t) && n.length > len) {
                best = b; len = n.length
            }
        }
        return best
    }

    private val REMODEL_VERBS = Regex(
        "\\b(improve|upgrade|remodel|renovate|rebuild|redesign|transform|turn|make|restyle|redo|enlarge|expand|" +
            "gawin|gawing|gawin mong|ayusin|pagandahin|baguhin|palakihin|i-upgrade|i-remodel|iupgrade|iremodel|ipaayos|paayos)\\b",
    )

    // ---- the turn ----

    fun reply(request: ChatRequest): ChatReply {
        val text = request.text.trim()
        val lang = language(text)
        val t = text.lowercase()
        val w = request.world

        if (text.isEmpty()) return say(lang, "I am listening, Creator.", "Nakikinig ako, Lumikha.", "I'm listening, Creator. Ano po iyon?")

        // 1. Revise a finished work.
        reviseOf(t, w)?.let { (work, critique) ->
            return ChatReply(
                say(lang, "I will carry your words to the makers of \"${work.title}\". A new version will follow.",
                    "Dadalhin ko ang iyong salita sa mga gumawa ng \"${work.title}\". Gagawa sila ng bagong bersyon.",
                    "Noted, Creator. Ire-revise namin ang \"${work.title}\" ayon sa sinabi mo.").reply,
                ChatAction.Revise(work.commandId, critique), source = SOURCE,
            )
        }

        // 2. Remodel a building.
        val building = buildingIn(t, w.buildings) ?: if (Regex("\\b(it|ito|iyan|yan|yun|iyon)\\b").containsMatchIn(t)) lastBuilding(request) else null
        val motif = motifIn(t)
        val remodelVerb = REMODEL_VERBS.containsMatchIn(t) || Regex("\\b(look like|parang|katulad|into)\\b").containsMatchIn(t)
        if (motif != null && motif !in w.motifs && (building != null || remodelVerb)) {
            val opts = w.motifs.joinToString(", ") { it.label }
            return say(lang,
                "The people have never seen a ${motif.label.lowercase()}, Creator. Perhaps an expedition will bring one home; for now they know $opts.",
                "Hindi pa nakakakita ang mga tao ng ${motif.label.lowercase()}, Lumikha. Baka maiuwi ito ng isang ekspedisyon; sa ngayon, alam nila ang $opts.",
                "Wala pang ${motif.label} style ang mga tao, Creator. Baka maiuwi ng isang expedition! For now: $opts.")
        }
        if (building != null && motif != null && (remodelVerb || t.split(" ").size <= 6)) {
            return remodel(lang, building, motif, w)
        }
        if (building != null && remodelVerb && motif == null && !isQuestion(t)) {
            val opts = w.motifs.joinToString(", ") { it.label }
            return say(lang,
                "Gladly, Creator. How shall ${building.name} look when the Builders are done? A $opts?",
                "Masusunod, Lumikha. Anong anyo ang gusto mo para sa ${building.name}? $opts?",
                "Sige, Creator! Anong style ang gusto mo para sa ${building.name}? $opts?")
        }
        if (motif != null && remodelVerb && building == null) {
            val names = w.buildings.take(5).joinToString(", ") { it.name }
            return say(lang,
                "A ${motif.label.lowercase()} it shall be. Which building should become one, Creator: $names?",
                "Isang ${motif.label.lowercase()}, masusunod. Aling gusali ang gagawin, Lumikha: $names?",
                "${motif.label} it is! Aling building ang gagawin natin, Creator: $names?")
        }

        // 3. Who is doing what.
        if (w.mentioned.isNotEmpty() && (isQuestion(t) || t.contains("doing") || t.contains("ginagawa") || t.contains("kumusta") || t.contains("kamusta"))) {
            val lines = w.mentioned.take(3).map { c ->
                when (lang) {
                    Lang.EN -> "${c.name}, our level ${c.level} ${c.role}, is ${c.doing.replaceFirstChar { it.lowercase() }}."
                    Lang.TL -> "Si ${c.name}, ang ating ${c.role} (level ${c.level}), ay kasalukuyang: ${c.doing.replaceFirstChar { it.lowercase() }}."
                    Lang.TAGLISH -> "Si ${c.name} (${c.role}, level ${c.level}) ay busy ngayon: ${c.doing.replaceFirstChar { it.lowercase() }}."
                }
            }
            return ChatReply(lines.joinToString(" "), ChatAction.Converse, source = SOURCE)
        }

        // 4a. Phase 8A: what the people conceived of their own free will.
        // Only a question about the island's own people, so "create a poem about guilds" stays a decree
        // and "what is a guild?" stays a real-world answer.
        if (CREATIONS.containsMatchIn(t) && isQuestion(t) && (ISLAND.containsMatchIn(t) || OWN_IDEAS.containsMatchIn(t))) return ChatReply(creations(lang, w), ChatAction.Converse, source = SOURCE)

        // 4. How is the world doing.
        if (STATUS.containsMatchIn(t)) return ChatReply(status(lang, w), ChatAction.Converse, source = SOURCE)

        // 5. Real-world work (Phase 5.3): a commission for the people, or a direct answer now.
        commissionIn(t)?.let { (d, topic) ->
            return ChatReply(say(lang,
                "A worthy task, Creator. The scholars will research $topic and deliver a full $d to the Archive.",
                "Isang marangal na gawain, Lumikha. Sasaliksikin ng mga iskolar ang $topic at maghahatid ng buong $d sa Archive.",
                "Noted, Creator! Ire-research ng scholars ang $topic, at may buong $d sa Archive pag tapos na.").reply,
                ChatAction.Commission(d, topic), source = SOURCE)
        }
        knowledgeTopic(t)?.let { topic ->
            return ChatReply(say(lang, "Here is what I can offer on $topic, Creator.",
                "Narito ang maibibigay ko tungkol sa $topic, Lumikha.",
                "Heto ang masasabi ko about $topic, Creator.").reply, ChatAction.Answer(topic), source = SOURCE)
        }

        // 6. Beautify, build, research, create: the decree parser, then Tagalog phrasing.
        val tagalog = tagalogDecree(t)
        val decree = tagalog ?: LocalProphetRepository().parse(text)
        when (decree) {
            is Decree.Beautify -> return ChatReply(say(lang, LocalProphetRepository.BEAUTIFY_REPLY,
                "Sasagot ang buong isla, Lumikha. Magtatanim ang mga Civic Planner, magsesemento ang mga Builder at Architect, magsisindi ng ilaw ang mga Engineer, at ilalaan ng mga Storyteller ang ating mga landmark.",
                "Game, Creator! Buong isla ang tutulong: tanim ang Civic Planners, ayos ng daan ang Builders, ilaw ang Engineers, at dedication ang Storytellers.").reply,
                ChatAction.Beautify, source = SOURCE)
            is Decree.Build -> return ChatReply(say(lang, decree.reply,
                "Itatayo ito, Lumikha. Sisimulan ng mga Builder ang ${decree.structure}.",
                "Sige, itatayo natin ang ${decree.structure}, Creator! Simula na ang Builders.").reply,
                ChatAction.Build(decree.structure), source = SOURCE)
            is Decree.Research -> return ChatReply(say(lang, decree.reply,
                "Pag-aaralan ito, Lumikha. Ibabaling ng mga tao ang kanilang isip sa ${decree.techName}.",
                "Noted, Creator! Pag-aaralan na namin ang ${decree.techName}.").reply,
                ChatAction.Research(decree.techId, decree.techName), source = SOURCE)
            is Decree.Create -> return ChatReply(say(lang, decree.reply,
                "Magtitipon ang mga manlilikha. Isang ${decree.form} tungkol sa ${decree.topic} ang gagawin.",
                "Sige, Creator! Gagawa kami ng ${decree.form} about ${decree.topic}.").reply,
                ChatAction.Create(decree.form, decree.topic), source = SOURCE)
            is Decree.Remodel -> return remodel(lang, w.buildings.first { it.key == decree.targetKey }, decree.motif, w)
            is Decree.Commission -> return ChatReply(decree.reply, ChatAction.Commission(decree.deliverable, decree.topic), source = SOURCE)
            is Decree.Unknown -> {}
        }

        // 7. Small talk, thanks, and a warm question instead of a refusal.
        if (Regex("\\b(thanks|thank you|salamat|ty|nice|great|ganda|galing|astig)\\b").containsMatchIn(t)) {
            return say(lang, "It is my joy to serve, Creator. The people feel your care.",
                "Kagalakan kong maglingkod, Lumikha. Ramdam ng mga tao ang iyong malasakit.",
                "Walang anuman, Creator! Ramdam ng mga tao ang care mo.")
        }
        if (Regex("^(hi|hello|hey|good (morning|evening|afternoon)|magandang (umaga|gabi|hapon)|uy|musta)\\b").containsMatchIn(t)) {
            return ChatReply(say(lang, "Welcome back, Creator.", "Maligayang pagbabalik, Lumikha.", "Uy, welcome back, Creator!").reply +
                " " + status(lang, w), ChatAction.Converse, source = SOURCE)
        }
        return say(lang,
            "I am listening, Creator, but I am not sure what you wish. Shall I remodel a building (\"make the sanctuary a palace\"), beautify the island, study a field, raise something new, or simply tell you how the people are?",
            "Nakikinig ako, Lumikha, ngunit hindi ko pa tiyak ang iyong nais. Gusto mo bang baguhin ang isang gusali (\"gawin mong palasyo ang sanctuary\"), pagandahin ang isla, mag-aral ng bagong kaalaman, magtayo ng bago, o kumustahin ang mga tao?",
            "Nakikinig ako, Creator, pero di ko pa sure kung ano ang gusto mo. Remodel ba ng building (\"gawin mong palasyo yung sanctuary\"), beautify ang isla, research, build, o status update lang?")
    }

    private val DELIVERABLE_WORDS = linkedMapOf(
        "report" to "report", "ulat" to "report", "guide" to "guide", "gabay" to "guide", "manual" to "guide",
        "outline" to "outline", "balangkas" to "outline", "plan" to "plan", "plano" to "plan", "checklist" to "checklist",
        "summary" to "summary", "buod" to "summary", "tutorial" to "tutorial", "code" to "code", "script" to "code",
    )
    private val PEOPLE_DO = Regex("\\b(commission|have the people|let the people|ask the people|have the scholars|the people should|magpagawa|ipagawa|pagawin|ipa-?research|ipasaliksik|saliksikin)\\b")
    private val MAKE = Regex("\\b(write|prepare|draft|make|create|produce|compile|gumawa|sumulat|gawan|gawa)\\b")
    private val TOPIC = Regex("\\b(?:about|on|regarding|for|tungkol sa|ukol sa|research|saliksikin|ipa-?research)\\s+(?:the |ang |mga )?(.+)$")
    private val ISLAND = Regex("\\b(people|citizens?|town|island|bayan|isla|mamamayan|tao|sanctuary|world|mundo|era|population|prophet|propeta)\\b")
    private val ASK = Regex("^(?:please |pls |prophet,? |propeta,? )?(what is|what are|what's|how do i|how do you|how do|how does|how to|how can i|how can|how should|why do|why does|why is|explain|tell me about|give me|summarize|compare|list the|ano ang|ano yung|ano ba ang|paano|bakit|ipaliwanag|ikumpara)\\s+(.+)")

    /** "have the people research X", "write a report on X", "magpagawa ng gabay tungkol sa X": (deliverable, topic). */
    fun commissionIn(t: String): Pair<String, String>? {
        val words = tokens(t)
        val d = words.firstNotNullOfOrNull { DELIVERABLE_WORDS[it] }
        val people = PEOPLE_DO.containsMatchIn(t)
        val researchOther = words.firstOrNull() == "research" && LocalProphetRepository.techIn(t) == null
        if (!(people || researchOther || (d != null && MAKE.containsMatchIn(t)))) return null
        val topic = TOPIC.find(t)?.groupValues?.get(1)
            ?: d?.let { w -> t.substringAfter(DELIVERABLE_WORDS.entries.first { it.value == w && it.key in words }.key, "").trim() }
        val clean = topic?.trim()?.trimEnd('.', '!', '?')?.removePrefix("a ")?.removePrefix("an ")?.trim()
        if (clean.isNullOrEmpty()) return null
        val kind = d ?: if (Regex("\\b(program|app|software)\\b").containsMatchIn(t)) "code" else "report"
        return kind to clean.take(120)
    }

    /** A direct real-world question ("how do I...", "paano...") that is not about the island: its topic. */
    fun knowledgeTopic(t: String): String? {
        val m = ASK.find(t.trim().lowercase()) ?: return null
        if (ISLAND.containsMatchIn(t)) return null
        return m.groupValues[2].trim().trimEnd('?', '.', '!').takeIf { it.length >= 3 }?.take(120)
    }

    /** Offline: honest about not having researched, but still a usable, clean framework. */
    fun research(r: ResearchRequest): ResearchAnswer {
        val topic = r.topic.trim().replaceFirstChar { it.uppercase() }
        return ResearchAnswer(topic, offlineFramework(topic, "answer"), SOURCE)
    }

    fun offlineFramework(topic: String, deliverable: String): String = buildString {
        appendLine("# ${topic.replaceFirstChar { it.uppercase() }}")
        appendLine()
        appendLine("> Offline draft: there was no connection to the research model, so this is a framework to fill in, not researched facts. Ask again when you are online for the full ${if (deliverable == "answer") "answer" else deliverable}.")
        appendLine()
        appendLine("## Key questions")
        appendLine("1. What is $topic, in one or two sentences?")
        appendLine("2. What are its main parts, options or steps?")
        appendLine("3. What does it need: cost, time, tools, skills?")
        appendLine("4. What are the risks, limits and common mistakes?")
        appendLine()
        appendLine("## Where to check")
        appendLine("- Official guides, standards or regulations that apply where you are")
        appendLine("- Manufacturer or provider documentation")
        appendLine("- Recent, reputable reviews or case studies")
        appendLine()
        appendLine("## Next steps")
        appendLine("- [ ] Answer the key questions above")
        appendLine("- [ ] Note the sources and dates")
        append("- [ ] Decide what to do next")
    }

    private val STATUS = Regex(
        "\\b(how is|how's|how are|status|update|what's happening|whats happening|what is happening|news|report|" +
            "kumusta|kamusta|musta|anong nangyayari|ano ang nangyayari|ano na|balita|lagay)\\b",
    )

    private fun isQuestion(t: String) = t.contains('?') ||
        Regex("^(what|who|how|where|why|when|is|are|does|ano|anong|sino|paano|saan|bakit|kailan|nasaan)\\b").containsMatchIn(t)

    private fun say(lang: Lang, en: String, tl: String, taglish: String) =
        ChatReply(when (lang) { Lang.EN -> en; Lang.TL -> tl; Lang.TAGLISH -> taglish }, ChatAction.Converse, source = SOURCE)

    private fun remodel(lang: Lang, b: BuildingFact, m: Motif, w: LiveWorld): ChatReply {
        b.remodeling?.let { (busy, pct) ->
            return say(lang,
                "The Builders are already turning ${b.name} into a ${busy.label.lowercase()}, Creator; it is $pct% done. Let them finish first?",
                "Ginagawa na ng mga Builder na ${busy.label.lowercase()} ang ${b.name}, Lumikha; $pct% na ito. Hintayin muna nating matapos?",
                "Ongoing pa ang remodel ng ${b.name} into a ${busy.label.lowercase()}, Creator, $pct% na. Tapusin muna natin?")
        }
        val title = "${b.name} as a ${m.label}"
        val reply = when (lang) {
            Lang.EN -> "A ${m.label.lowercase()} worthy of you, Creator. The Builders and Architects begin remodeling ${b.name} now; watch it rise on the island."
            Lang.TL -> "Isang ${m.label.lowercase()} na karapat-dapat sa iyo, Lumikha. Sinisimulan na ng mga Builder at Architect ang pagbabago sa ${b.name}; masdan mo ito sa isla."
            Lang.TAGLISH -> "Yes, Creator! Gagawin nating ${m.label.lowercase()} ang ${b.name}. Simula na ang Builders at Architects, abangan mo sa isla."
        }
        return ChatReply(reply, ChatAction.Remodel(b.key, b.name, m, title), source = SOURCE)
    }

    /** The building talked about most recently in the conversation ("make it a palace"). */
    private fun lastBuilding(request: ChatRequest): BuildingFact? {
        for (turn in request.history.asReversed()) buildingIn(turn.text, request.world.buildings)?.let { return it }
        return null
    }

    private fun reviseOf(t: String, w: LiveWorld): Pair<WorkFact, String>? {
        if (!Regex("\\b(revise|rewrite|redo|edit|rework|ulitin|isulat muli|baguhin|ayusin)\\b").containsMatchIn(t)) return null
        val work = w.works.firstOrNull { wk ->
            val title = wk.title.lowercase().removePrefix("the ")
            title.length >= 4 && (t.contains(title) || title.split(" ").filter { it.length >= 5 }.let { ws -> ws.isNotEmpty() && ws.count { t.contains(it) } * 2 >= ws.size })
        } ?: return null
        return work to t
    }

    /** Tagalog decree phrasing the English parser doesn't know. */
    private fun tagalogDecree(t: String): Decree? {
        if (Regex("\\b(pagandahin|ayusin|i-upgrade|gandahan)\\b.*\\b(isla|mundo|bayan|lahat|buong)\\b").containsMatchIn(t)) {
            return Decree.Beautify("the island", "")
        }
        Regex("\\b(magtayo|itayo|magpatayo|ipatayo|gumawa)\\s+(ka\\s+|kayo\\s+|tayo\\s+)?(ng|nang)\\s+(.+)$").find(t)?.let { m ->
            val what = m.groupValues[4].trim().removePrefix("isang ").removePrefix("bagong ").trim()
            if (what.isNotEmpty() && LocalProphetRepository.FORMS.none { Regex("\\b$it\\b").containsMatchIn(what) }) {
                return Decree.Build(what.replaceFirstChar { it.uppercase() }, "")
            }
        }
        Regex("\\b(pag-aralan|pagaralan|aralin|saliksikin|tuklasin)\\s+(ang|yung|ng)?\\s*(.+)$").find(t)?.let { m ->
            val q = m.groupValues[3]
            TechCatalog.nodes.filter { q.contains(it.name.lowercase()) || q.contains(it.id.lowercase().replace('_', ' ')) }
                .maxByOrNull { it.name.length }?.let { return Decree.Research(it.id, it.name, "") }
        }
        Regex("\\b(sumulat|sulatan|gumawa|lumikha)\\s+(ka\\s+)?(ng|nang)\\s+(tula|kanta|awit|kuwento|kwento|sanaysay|programa)\\s*(tungkol sa|about)?\\s*(.*)$").find(t)?.let { m ->
            val form = mapOf("tula" to "poem", "kanta" to "song", "awit" to "song", "kuwento" to "story", "kwento" to "story", "sanaysay" to "essay", "programa" to "program")[m.groupValues[4]] ?: "poem"
            return Decree.Create(form, m.groupValues[6].trim().ifEmpty { "the world" }, "")
        }
        return null
    }

    private val CREATIONS = Regex("\\b(creations?|invent(ed|ions?)?|imagin\\w*|free will|citizen-conceived|naisip|naimbento|inimbento|likha ng mga tao|gawa ng mga tao|sariling gawa|bagong gawa|bagong naisip|traditions?|tradisyon|guilds?)\\b")

    private val OWN_IDEAS = Regex("\\b(naisip|free will|citizen-conceived|their (own )?(creations?|inventions?|ideas?)|nila)\\b")

    fun creations(lang: Lang, w: LiveWorld): String {
        val f = w.creations
        if (f == null) return when (lang) {
            Lang.EN -> "The people have not yet raised anything of their own design, Creator. Their first idea will come when they gather and dream."
            Lang.TL -> "Wala pang naitatayo ang mga tao mula sa sarili nilang disenyo, Lumikha. Darating ang una nilang ideya kapag sila'y nagtipon at nangarap."
            Lang.TAGLISH -> "Wala pa silang sariling creation, Creator. Pero darating din yan pag nag-gather at nag-dream sila!"
        }
        val latest = f.latest.joinToString("; ")
        val rising = f.underway.joinToString("; ")
        val culture = f.culture.joinToString("; ")
        val ai = f.latestAi.joinToString("; ")
        return when (lang) {
            Lang.EN -> buildString {
                append("Of their own free will the people have raised ${f.standing} creation${if (f.standing == 1) "" else "s"}")
                if (f.terrainShaped > 0) append(" and shaped the land ${f.terrainShaped} time${if (f.terrainShaped == 1) "" else "s"}")
                append(". ")
                if (latest.isNotEmpty()) append("Newest: $latest. ")
                if (rising.isNotEmpty()) append("Rising now: $rising. ")
                if (culture.isNotEmpty()) append("They have also invented $culture. ")
                if (ai.isNotEmpty()) append("Lately their imagination brought: $ai.")
            }.trim()
            Lang.TL -> buildString {
                append("Sa sariling kalooban, nakapagtayo ang mga tao ng ${f.standing} likha")
                if (f.terrainShaped > 0) append(" at ${f.terrainShaped} beses na hinubog ang lupa")
                append(". ")
                if (latest.isNotEmpty()) append("Pinakabago: $latest. ")
                if (rising.isNotEmpty()) append("Itinatayo ngayon: $rising. ")
                if (culture.isNotEmpty()) append("Nag-imbento rin sila ng $culture. ")
                if (ai.isNotEmpty()) append("Kamakailan ay naisip nila: $ai.")
            }.trim()
            Lang.TAGLISH -> buildString {
                append("Grabe, Creator! ${f.standing} creations na ang ginawa ng mga tao on their own")
                if (f.terrainShaped > 0) append(", plus ${f.terrainShaped} terraforming projects")
                append(". ")
                if (latest.isNotEmpty()) append("Pinakabago: $latest. ")
                if (rising.isNotEmpty()) append("Ginagawa pa: $rising. ")
                if (culture.isNotEmpty()) append("May bago rin silang $culture. ")
                if (ai.isNotEmpty()) append("Bagong naisip nila: $ai.")
            }.trim()
        }
    }

    fun status(lang: Lang, w: LiveWorld): String {
        val c = w.context
        val work = w.activeProjects.take(3)
        val beauty = if (w.beautyTier > 0) w.beautyTier else null
        return when (lang) {
            Lang.EN -> buildString {
                append("It is ${w.season} of Year ${c.worldYear}, in the ${c.eraName} era, and ${c.population} people live on the island. ")
                append(if (work.isEmpty()) "No great works are under way; the people study freely. " else "Under way: ${work.joinToString("; ")}. ")
                if (beauty != null) append("The island stands at beauty tier $beauty. ")
                w.notable.firstOrNull()?.let { append("${it.name}, our most seasoned ${it.role}, is ${it.doing.replaceFirstChar { ch -> ch.lowercase() }}.") }
            }.trim()
            Lang.TL -> buildString {
                append("${w.season} na ng Taong ${c.worldYear}, sa panahong ${c.eraName}, at ${c.population} ang naninirahan sa isla. ")
                append(if (work.isEmpty()) "Walang malaking proyekto ngayon; malayang nag-aaral ang mga tao. " else "Ginagawa ngayon: ${work.joinToString("; ")}. ")
                if (beauty != null) append("Nasa beauty tier $beauty ang isla. ")
                w.notable.firstOrNull()?.let { append("Si ${it.name}, ang pinakabihasang ${it.role}, ay abala: ${it.doing.replaceFirstChar { ch -> ch.lowercase() }}.") }
            }.trim()
            Lang.TAGLISH -> buildString {
                append("Okay naman, Creator! ${w.season} ng Year ${c.worldYear}, ${c.eraName} era, ${c.population} people sa isla. ")
                append(if (work.isEmpty()) "Walang big project ngayon, free study lang ang mga tao. " else "Ongoing: ${work.joinToString("; ")}. ")
                if (beauty != null) append("Beauty tier $beauty na ang isla. ")
                w.notable.firstOrNull()?.let { append("Si ${it.name} (${it.role}) ay busy: ${it.doing.replaceFirstChar { ch -> ch.lowercase() }}.") }
            }.trim()
        }
    }
}
