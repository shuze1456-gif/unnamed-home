package me.rerere.rikkahub.ui.pages.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PomodoroTest {
    private class FakeClock(var elapsed: Long = 5_000, var boot: String = "boot:4") : PomodoroClock {
        // Simulates manual changes to civil time; the timer never reads this value.
        var wallTime: Long = 10_000

        override fun read() = TimerReading(elapsed, boot)
    }

    @Test
    fun startPauseResumeAndReset() {
        val clock = FakeClock()
        val running = TimerSnapshot.Idle.apply(TimerAction.StartOrResume, clock.read())
        assertEquals(1_500L, running.display(clock.read()).remainingSeconds)

        clock.elapsed += 32_500
        val paused = running.apply(TimerAction.Pause, clock.read())
        assertEquals(TimerDisplay(TimerPhase.Paused, 1_467_500L), paused.display(clock.read()))

        clock.elapsed += 360_000
        assertEquals(1_467_500L, paused.display(clock.read()).remainingMillis)
        val resumed = paused.apply(TimerAction.StartOrResume, clock.read())

        clock.elapsed += 7_500
        assertEquals(1_460L, resumed.display(clock.read()).remainingSeconds)
        assertEquals(TimerSnapshot.Idle, resumed.apply(TimerAction.Reset, clock.read()))
    }

    @Test
    fun restoredRunningDeadlineUsesElapsedTimeAndIgnoresWallClockChanges() {
        val clock = FakeClock()
        val running = TimerSnapshot.Idle.apply(TimerAction.StartOrResume, clock.read())
        val stored = TimerSnapshotCodec.encode(running)

        clock.wallTime -= 3_600_000
        clock.elapsed += 123_000
        val restored = checkNotNull(TimerSnapshotCodec.decode(stored))
        assertEquals(TimerDisplay(TimerPhase.Running, 1_377_000L), restored.display(clock.read()))
    }

    @Test
    fun runningResetsAfterRebootButPausedStateRemains() {
        val clock = FakeClock()
        val running = TimerSnapshot.Idle.apply(TimerAction.StartOrResume, clock.read())
        clock.elapsed += 300_000
        val paused = running.apply(TimerAction.Pause, clock.read())

        clock.boot = "boot:5"
        clock.elapsed = 100
        assertEquals(TimerDisplay(TimerPhase.Idle, FOCUS_DURATION_MILLIS), running.display(clock.read()))
        assertEquals(TimerDisplay(TimerPhase.Paused, 1_200_000L), paused.display(clock.read()))
    }

    @Test
    fun reachingDeadlineNeverGoesNegativeAndCanStartAgain() {
        val clock = FakeClock()
        val running = TimerSnapshot.Idle.apply(TimerAction.StartOrResume, clock.read())
        clock.elapsed += FOCUS_DURATION_MILLIS - 1
        assertEquals(1L, running.display(clock.read()).remainingSeconds)
        clock.elapsed++
        assertEquals(TimerDisplay(TimerPhase.Finished, 0L), running.display(clock.read()))
        clock.elapsed += 10_000
        assertEquals(0L, running.display(clock.read()).remainingSeconds)
        val restarted = running.apply(TimerAction.StartOrResume, clock.read())
        assertEquals(TimerDisplay(TimerPhase.Running, FOCUS_DURATION_MILLIS), restarted.display(clock.read()))
    }

    @Test
    fun redundantActionsDoNotMoveDeadlineOrResetRemainingTime() {
        val clock = FakeClock()
        val running = TimerSnapshot.Idle.apply(TimerAction.StartOrResume, clock.read())
        clock.elapsed += 45_000
        assertEquals(running, running.apply(TimerAction.StartOrResume, clock.read()))
        val paused = running.apply(TimerAction.Pause, clock.read())
        assertEquals(paused, paused.apply(TimerAction.Pause, clock.read()))
        assertEquals(TimerSnapshot.Idle, paused.apply(TimerAction.Reset, clock.read()))
    }

    @Test
    fun staleProcessFallbackAndInvalidStorageFailSafely() {
        val running = TimerSnapshot.Running("process:old", 1_500_000)
        assertEquals(TimerPhase.Idle, running.display(TimerReading(100, "process:new")).phase)
        assertEquals(TimerSnapshot.Idle, TimerSnapshotCodec.decode("1|idle"))
        assertEquals(TimerSnapshot.Paused(500), TimerSnapshotCodec.decode("1|paused|500"))
        assertNull(TimerSnapshotCodec.decode("1|paused|-1"))
        assertNull(TimerSnapshotCodec.decode("1|running||100"))
        assertNull(TimerSnapshotCodec.decode("unexpected"))
    }
}
