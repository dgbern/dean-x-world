package com.deanxworld.domain.seed

import com.deanxworld.domain.engine.DeterministicRandom

/** Syllable names from a seeded RNG. Shared by genesis and Role-Synthesis newborns. */
object NameGenerator {
    private val onsets = listOf("", "b", "d", "f", "k", "l", "m", "n", "r", "s", "t", "v", "z", "th", "sh", "kr", "el")
    private val vowels = listOf("a", "e", "i", "o", "u", "ae", "io", "ia")
    private val codas = listOf("", "", "n", "r", "s", "l", "th", "m")

    fun next(rng: DeterministicRandom): String {
        val syllables = 2 + rng.nextInt(2)
        val sb = StringBuilder()
        repeat(syllables) {
            sb.append(onsets[rng.nextInt(onsets.size)]).append(vowels[rng.nextInt(vowels.size)])
            if (it == syllables - 1) sb.append(codas[rng.nextInt(codas.size)])
        }
        return sb.toString().replaceFirstChar { it.uppercase() }
    }
}
