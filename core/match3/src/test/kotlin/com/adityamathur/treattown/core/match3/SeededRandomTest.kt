package com.adityamathur.treattown.core.match3

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SeededRandomTest {

    @Test
    fun `same seed produces same sequence`() {
        val a = SeededRandom(42)
        val b = SeededRandom(42)
        repeat(1_000) { assertEquals(a.nextLong(), b.nextLong()) }
    }

    @Test
    fun `different seeds diverge`() {
        val a = SeededRandom(1)
        val b = SeededRandom(2)
        assertNotEquals(List(10) { a.nextLong() }, List(10) { b.nextLong() })
    }

    @Test
    fun `nextInt stays in bounds`() {
        val rng = SeededRandom(7)
        repeat(10_000) { assertTrue(rng.nextInt(6) in 0 until 6) }
    }

    @Test
    fun `restoring saved state resumes the sequence`() {
        val rng = SeededRandom(99)
        repeat(5) { rng.nextLong() }
        val saved = rng.state
        val expected = rng.nextLong()
        assertEquals(expected, SeededRandom(saved).nextLong())
    }
}
