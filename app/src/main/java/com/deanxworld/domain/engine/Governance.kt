package com.deanxworld.domain.engine

import com.deanxworld.domain.model.Government
import com.deanxworld.domain.model.GovernmentForm
import com.deanxworld.domain.model.Project

/**
 * Phase 6A: the Prophet relays the Creator's decrees to the government of the day, and its form
 * shapes how the work is carried out. Decrees stay divine inspiration: they are never refused.
 */
object Governance {
    /** A Monarch commands many hands; a Council plans tightly; a Republic spreads work across ministries. */
    fun shape(gov: Government?, p: Project): Project = when (gov?.form) {
        null -> p
        GovernmentForm.MONARCHY -> p.copy(maxAssignees = p.maxAssignees * 125 / 100)
        GovernmentForm.TECHNOCRACY -> p.copy(workRequired = p.workRequired * 90 / 100)
        GovernmentForm.REPUBLIC -> p.copy(maxAssignees = p.maxAssignees * 110 / 100, workRequired = p.workRequired * 95 / 100)
    }

    fun leaderLine(gov: Government): String = "${gov.form.leaderTitle} ${gov.leaderName}".trim()

    /** One sentence the Prophet adds when it carries a decree to the government. */
    fun relay(gov: Government?): String? {
        gov ?: return null
        val who = leaderLine(gov)
        return when (gov.form) {
            GovernmentForm.MONARCHY -> "I carry your word to $who, and the Royal Court commands every free hand to it."
            GovernmentForm.TECHNOCRACY -> "I carry your word to $who; the Council plans it to the last detail, so it needs less work."
            GovernmentForm.REPUBLIC -> "I carry your word to $who, and the Cabinet shares it among the ministries."
        }
    }
}
