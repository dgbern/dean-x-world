package com.deanxworld.domain.engine

import com.deanxworld.domain.model.MethodStyle
import com.deanxworld.domain.model.ScaleStyle

/** What the friction and trial math needs to know about one team member. */
data class Member(val roleId: String, val level: Int, val method: MethodStyle, val scale: ScaleStyle)

/** Style counts of one team. */
data class StyleMix(val theoretical: Int, val experimental: Int, val minimalist: Int, val monumental: Int) {
    val size get() = theoretical + experimental

    /** Both sides of the method axis hold at least 25% of the team. */
    val crossMethod get() = size > 0 && theoretical * 4 >= size && experimental * 4 >= size
    val crossScale get() = size > 0 && minimalist * 4 >= size && monumental * 4 >= size

    fun flavor(): String {
        val m = when {
            theoretical > experimental -> "Theoretical"
            experimental > theoretical -> "Experimental"
            else -> "Balanced"
        }
        val s = when {
            minimalist > monumental -> "Minimalist"
            monumental > minimalist -> "Monumental"
            else -> "Balanced"
        }
        return "$m, $s"
    }

    val monumentalMajority get() = monumental > minimalist

    companion object {
        val EMPTY = StyleMix(0, 0, 0, 0)
        fun of(team: Collection<Member>) = StyleMix(
            theoretical = team.count { it.method == MethodStyle.THEORETICAL },
            experimental = team.count { it.method == MethodStyle.EXPERIMENTAL },
            minimalist = team.count { it.scale == ScaleStyle.MINIMALIST },
            monumental = team.count { it.scale == ScaleStyle.MONUMENTAL },
        )
    }
}

/**
 * Non-Evil Creative Friction. Every modifier is weighted by the style's share of the team,
 * in integer percent or basis points, so results stay exact and deterministic.
 */
object StyleRules {
    // Research work rate, percent.
    private const val THEO_RATE = -10
    private const val EXP_RATE = 10
    private const val MINI_RATE = 5
    private const val MONO_RATE = -5

    // Prototype success, basis points.
    private const val THEO_SUCCESS = 500
    private const val EXP_SUCCESS = -500
    private const val MONO_SUCCESS = -500
    const val CROSS_BONUS_BP = 500

    // Retry bonus earned per failure, basis points (method axis).
    private const val THEO_RETRY = 1_000
    private const val EXP_RETRY = 1_500

    /** Percent added to a project's work rate (-10..+10). */
    fun ratePct(mix: StyleMix): Int {
        val n = mix.size
        if (n == 0) return 0
        return (mix.theoretical * THEO_RATE + mix.experimental * EXP_RATE +
            mix.minimalist * MINI_RATE + mix.monumental * MONO_RATE) / n
    }

    /** Styles' effect on prototype success, without cross-pollination. */
    fun styleSuccessBp(mix: StyleMix): Int {
        val n = mix.size
        if (n == 0) return 0
        return (mix.theoretical * THEO_SUCCESS + mix.experimental * EXP_SUCCESS + mix.monumental * MONO_SUCCESS) / n
    }

    fun crossBonusBp(mix: StyleMix): Int =
        (if (mix.crossMethod) CROSS_BONUS_BP else 0) + (if (mix.crossScale) CROSS_BONUS_BP else 0)

    /** Bonus added to the next attempt after a failure: 10–15 pp. */
    fun retryBonusBp(mix: StyleMix): Int {
        val n = mix.size
        if (n == 0) return THEO_RETRY
        return (mix.theoretical * THEO_RETRY + mix.experimental * EXP_RETRY) / n
    }
}
