package me.rerere.rikkahub.ui.pages.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.nav.BackButton
import org.koin.compose.koinInject
import java.io.IOException

@Composable
internal fun HomePage(timer: PomodoroTimer = koinInject()) {
    val snapshot by timer.snapshot.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var storageError by remember { mutableStateOf(false) }
    var display by remember { mutableStateOf<TimerDisplay?>(null) }

    suspend fun loadTimer() {
        storageError = false
        try {
            timer.load()
        } catch (_: IOException) {
            storageError = true
        }
    }

    LaunchedEffect(timer) { loadTimer() }
    LaunchedEffect(snapshot, lifecycle, timer) {
        val saved = snapshot ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                val current = timer.display(saved)
                display = current
                if (current.phase != TimerPhase.Running) break
                // Refresh exactly when the displayed second changes; don't write on a tick.
                delay((current.remainingMillis - 1) % 1_000 + 1)
            } while (true)
        }
    }

    fun dispatch(action: TimerAction) {
        if (busy) return
        busy = true
        storageError = false
        scope.launch {
            try {
                timer.apply(action)
            } catch (_: IOException) {
                storageError = true
            } finally {
                busy = false
            }
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.home_title)) },
            navigationIcon = { BackButton() },
        )
    }) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.home_today), style = MaterialTheme.typography.headlineMedium)
                val current = display
                if (current != null) {
                    FocusTimerCard(current, busy, ::dispatch)
                } else if (!storageError) {
                    CircularProgressIndicator()
                }
                if (storageError) {
                    Text(
                        stringResource(R.string.home_timer_storage_error),
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (snapshot == null) {
                        OutlinedButton(onClick = { scope.launch { loadTimer() } }) {
                            Text(stringResource(R.string.home_timer_retry))
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.home_timer_foreground_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FocusTimerCard(display: TimerDisplay, busy: Boolean, onAction: (TimerAction) -> Unit) {
    val seconds = display.remainingSeconds
    val primaryText = when (display.phase) {
        TimerPhase.Running -> R.string.home_timer_pause
        TimerPhase.Paused -> R.string.home_timer_resume
        TimerPhase.Idle, TimerPhase.Finished -> R.string.home_timer_start
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.home_timer_title), style = MaterialTheme.typography.titleLarge)
            Text(
                text = stringResource(R.string.home_timer_counter, seconds / 60, seconds % 60),
                style = MaterialTheme.typography.displayLarge,
                fontFamily = FontFamily.Monospace,
            )
            if (display.phase == TimerPhase.Finished) {
                Text(stringResource(R.string.home_timer_finished), style = MaterialTheme.typography.bodyMedium)
            }
            Button(
                onClick = {
                    onAction(
                        if (display.phase == TimerPhase.Running) TimerAction.Pause else TimerAction.StartOrResume
                    )
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(primaryText))
            }
            OutlinedButton(
                onClick = { onAction(TimerAction.Reset) },
                enabled = !busy && display.phase != TimerPhase.Idle,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.home_timer_reset))
            }
        }
    }
}
