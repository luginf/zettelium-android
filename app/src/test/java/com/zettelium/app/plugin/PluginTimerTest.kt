package com.zettelium.app.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginTimerTest {
    private val pomodoro = TimerSpec("P", listOf(TimerPhase(60, "work"), TimerPhase(10, "pause")), repeat = true)

    @Test
    fun parsesTimerOutput() {
        val outcome = parsePluginOutput("C\n1\nPomodoro\n1500\tWork\n300\tBreak\n0\tignored\nbad")
        val spec = (outcome as PluginOutcome.Timer).spec
        assertEquals("Pomodoro", spec.title)
        assertTrue(spec.repeat)
        assertEquals(listOf(TimerPhase(1500, "Work"), TimerPhase(300, "Break")), spec.phases)
    }

    @Test
    fun stopwatchHasNoPhaseAndNeverRepeats() {
        val spec = (parsePluginOutput("C\n1\nChrono") as PluginOutcome.Timer).spec
        assertTrue(spec.phases.isEmpty())
        assertFalse(spec.repeat)
        val t = RunningTimer(spec, 1000)
        assertEquals(TimerPosition(-1, 0, 65_000, false), t.position(66_000))
    }

    @Test
    fun countdownFinishes() {
        val t = RunningTimer(TimerSpec("T", listOf(TimerPhase(30, "T")), false), 0)
        assertEquals(29_000, t.position(1000).shownMs)
        assertFalse(t.position(29_999).finished)
        assertTrue(t.position(30_000).finished)
        assertEquals(0, t.position(99_000).shownMs)
    }

    @Test
    fun pomodoroCyclesAndStepsChange() {
        val t = RunningTimer(pomodoro, 0)
        assertEquals(0, t.position(0).phase)
        assertEquals("pause", t.label(t.position(60_000)))
        assertEquals(1L, t.position(60_000).step)
        val again = t.position(70_500)
        assertEquals(0, again.phase)
        assertEquals(2L, again.step)
        assertEquals(59_500, again.shownMs)
    }

    @Test
    fun pauseFreezesTime() {
        val t = RunningTimer(pomodoro, 0)
        t.toggle(10_000)
        assertTrue(t.paused)
        assertEquals(50_000, t.position(500_000).shownMs)
        t.toggle(500_000)
        assertEquals(45_000, t.position(505_000).shownMs)
    }

    @Test
    fun formatsTime() {
        assertEquals("25:00", formatTimer(1_500_000, true))
        assertEquals("0:01", formatTimer(1, true))
        assertEquals("0:00", formatTimer(999, false))
        assertEquals("1:02:03", formatTimer(3_723_000, false))
    }

    @Test
    fun rejectsTooShortBody() {
        assertNull(parseTimerSpec("1"))
        assertNotNull(parseTimerSpec("0\nx"))
    }
}
