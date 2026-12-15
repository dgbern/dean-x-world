package com.deanxworld.domain

import com.deanxworld.domain.engine.Member
import com.deanxworld.domain.engine.StyleMix
import com.deanxworld.domain.engine.StyleRules
import com.deanxworld.domain.model.MethodStyle.EXPERIMENTAL
import com.deanxworld.domain.model.MethodStyle.THEORETICAL
import com.deanxworld.domain.model.ScaleStyle.MINIMALIST
import com.deanxworld.domain.model.ScaleStyle.MONUMENTAL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StyleRulesTest {
    private fun mix(theo: Int, exp: Int, mini: Int, mono: Int) = StyleMix(theo, exp, mini, mono)

    @Test fun `70-30 theoretical team with balanced scale`() {
        val m = mix(theo = 7, exp = 3, mini = 5, mono = 5)
        assertEquals(-4, StyleRules.ratePct(m)) // (-70 + 30 + 25 - 25) / 10
        assertEquals(-50, StyleRules.styleSuccessBp(m)) // (3500 - 1500 - 2500) / 10
        assertEquals(1_000, StyleRules.crossBonusBp(m)) // both axes cross-pollinate
        assertEquals(1_150, StyleRules.retryBonusBp(m)) // (7 * 1000 + 3 * 1500) / 10
    }

    @Test fun `25 percent is the cross-pollination line`() {
        assertTrue(mix(theo = 3, exp = 1, mini = 4, mono = 0).crossMethod) // 1 of 4
        assertFalse(mix(theo = 4, exp = 1, mini = 5, mono = 0).crossMethod) // 1 of 5
        assertFalse(mix(theo = 3, exp = 1, mini = 4, mono = 0).crossScale)
    }

    @Test fun `pure styles hit the extremes`() {
        assertEquals(-15, StyleRules.ratePct(mix(4, 0, 0, 4))) // theoretical + monumental: -10 - 5
        assertEquals(15, StyleRules.ratePct(mix(0, 4, 4, 0))) // experimental + minimalist: +10 + 5
        assertEquals(1_500, StyleRules.retryBonusBp(mix(0, 4, 4, 0)))
        assertEquals(0, StyleRules.ratePct(StyleMix.EMPTY))
    }

    @Test fun `flavor names the majority on each axis`() {
        val team = listOf(
            Member("MAKER", 1, EXPERIMENTAL, MONUMENTAL),
            Member("MAKER", 1, EXPERIMENTAL, MONUMENTAL),
            Member("MAKER", 1, THEORETICAL, MINIMALIST),
        )
        assertEquals("Experimental, Monumental", StyleMix.of(team).flavor())
        assertEquals("Balanced, Balanced", mix(1, 1, 1, 1).flavor())
    }
}
