package me.rerere.rikkahub.ui.pages.home

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID

internal class PomodoroTimer(
    context: Context,
    private val clock: PomodoroClock = AndroidPomodoroClock(context),
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "home-pomodoro-v1.timer"))
    private val mutex = Mutex()
    private val mutableSnapshot = MutableStateFlow<TimerSnapshot?>(null)
    val snapshot = mutableSnapshot.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (mutableSnapshot.value != null) return@withLock
            // Resolve the boot marker on IO before the UI starts reading the clock.
            clock.read()
            val saved = try {
                TimerSnapshotCodec.decode(file.readFully().decodeToString())
            } catch (_: FileNotFoundException) {
                null
            }
            mutableSnapshot.value = saved ?: TimerSnapshot.Idle
        }
    }

    fun display(value: TimerSnapshot): TimerDisplay = value.display(clock.read())

    suspend fun apply(action: TimerAction) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val previous = checkNotNull(mutableSnapshot.value)
            val next = previous.apply(action, clock.read())
            if (next == previous) return@withLock
            val output = file.startWrite()
            try {
                output.write(TimerSnapshotCodec.encode(next).encodeToByteArray())
                file.finishWrite(output)
            } catch (error: Exception) {
                file.failWrite(output)
                throw error
            }
            mutableSnapshot.value = next
        }
    }
}

private class AndroidPomodoroClock(context: Context) : PomodoroClock {
    private val bootId by lazy {
        val bootCount = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        } catch (_: SecurityException) {
            -1
        }
        // If this device hides the boot count, only trust deadlines from this process.
        if (bootCount >= 0) "boot:$bootCount" else "process:${UUID.randomUUID()}"
    }

    override fun read(): TimerReading = TimerReading(SystemClock.elapsedRealtime(), bootId)
}
