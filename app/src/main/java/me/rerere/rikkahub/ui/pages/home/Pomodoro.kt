package me.rerere.rikkahub.ui.pages.home

internal const val FOCUS_DURATION_MILLIS = 25 * 60 * 1000L

internal enum class TimerPhase { Idle, Running, Paused, Finished }

internal enum class TimerAction { StartOrResume, Pause, Reset }

internal data class TimerReading(val elapsedMillis: Long, val bootId: String)

internal fun interface PomodoroClock {
    fun read(): TimerReading
}

internal data class TimerDisplay(val phase: TimerPhase, val remainingMillis: Long) {
    val remainingSeconds: Long get() = (remainingMillis + 999) / 1000
}

internal sealed interface TimerSnapshot {
    data object Idle : TimerSnapshot

    data class Running(val bootId: String, val deadlineMillis: Long) : TimerSnapshot {
        init {
            require(bootId.isNotBlank() && deadlineMillis > 0)
        }
    }

    data class Paused(val remainingMillis: Long) : TimerSnapshot {
        init {
            require(remainingMillis in 1..FOCUS_DURATION_MILLIS)
        }
    }

    fun display(now: TimerReading): TimerDisplay = when (this) {
        Idle -> TimerDisplay(TimerPhase.Idle, FOCUS_DURATION_MILLIS)
        is Paused -> TimerDisplay(TimerPhase.Paused, remainingMillis)
        is Running -> if (bootId != now.bootId) {
            TimerDisplay(TimerPhase.Idle, FOCUS_DURATION_MILLIS)
        } else {
            val remaining = (deadlineMillis - now.elapsedMillis).coerceIn(0, FOCUS_DURATION_MILLIS)
            TimerDisplay(if (remaining == 0L) TimerPhase.Finished else TimerPhase.Running, remaining)
        }
    }

    fun apply(action: TimerAction, now: TimerReading): TimerSnapshot {
        val (phase, remaining) = display(now)
        return when (action) {
            TimerAction.StartOrResume -> when (phase) {
                TimerPhase.Running -> this
                TimerPhase.Paused -> Running(now.bootId, now.elapsedMillis + remaining)
                TimerPhase.Idle, TimerPhase.Finished -> Running(now.bootId, now.elapsedMillis + FOCUS_DURATION_MILLIS)
            }
            TimerAction.Pause -> if (phase == TimerPhase.Running) Paused(remaining) else this
            TimerAction.Reset -> Idle
        }
    }
}

internal object TimerSnapshotCodec {
    fun encode(snapshot: TimerSnapshot): String = when (snapshot) {
        TimerSnapshot.Idle -> "1|idle"
        is TimerSnapshot.Paused -> "1|paused|${snapshot.remainingMillis}"
        is TimerSnapshot.Running -> "1|running|${snapshot.bootId}|${snapshot.deadlineMillis}"
    }

    fun decode(encoded: String): TimerSnapshot? {
        val parts = encoded.split('|')
        if (parts.firstOrNull() != "1") return null
        return try {
            when {
                parts.size == 2 && parts[1] == "idle" -> TimerSnapshot.Idle
                parts.size == 3 && parts[1] == "paused" -> TimerSnapshot.Paused(parts[2].toLong())
                parts.size == 4 && parts[1] == "running" -> TimerSnapshot.Running(parts[2], parts[3].toLong())
                else -> null
            }
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
