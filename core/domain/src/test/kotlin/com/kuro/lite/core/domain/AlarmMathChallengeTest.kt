package com.kuro.lite.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AlarmMathChallengeTest {

    @Test
    fun generatesProblemsWithinExpectedBoundsAndValidatesAnswers() {
        val problems = AlarmMathChallenge.generate(count = 3, random = Random(42))
        assertEquals(3, problems.size)

        problems.forEach { problem ->
            assertTrue(problem.a in 13..29)
            assertTrue(problem.b in 6..9)
            assertTrue(AlarmMathChallenge.isCorrect(problem, " ${problem.answer} "))
            assertFalse(AlarmMathChallenge.isCorrect(problem, "${problem.answer + 1}"))
            assertFalse(AlarmMathChallenge.isCorrect(problem, "abc"))
        }
    }
}
