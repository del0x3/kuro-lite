package com.kuro.lite.core.domain

import kotlin.random.Random

data class MathProblem(val a: Int, val b: Int) {
    val answer: Int get() = a * b
}

/**
 * Generates emergency math fallback challenges for emergency mode and alarm fallback exit.
 */
object AlarmMathChallenge {
    fun generate(count: Int = 3, random: Random = Random.Default): List<MathProblem> =
        List(count) {
            val a = random.nextInt(13, 30)
            val b = random.nextInt(6, 10)
            MathProblem(a, b)
        }

    fun isCorrect(problem: MathProblem, input: String): Boolean =
        input.trim().toIntOrNull() == problem.answer
}
