package com.zettelium.app.ui

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.plugin.RunningTimer
import com.zettelium.app.plugin.TimerSpec
import com.zettelium.app.plugin.formatTimer
import kotlinx.coroutines.delay

/** Minuteur lancé par un greffon ({timer: ...}) : un seul, pour tout le processus. */
object PluginTimerState {
    var timer by mutableStateOf<RunningTimer?>(null)
    var now by mutableLongStateOf(0L)
    var flashUntil by mutableLongStateOf(0L)

    fun start(spec: TimerSpec) {
        val t = System.currentTimeMillis()
        now = t
        flashUntil = 0
        timer = RunningTimer(spec, t)
    }
}

/** Horloge, montée à la racine : sonne à chaque nouvelle phase, même hors de l'éditeur. */
@Composable
fun PluginTimerTicker() {
    val timer = PluginTimerState.timer ?: return
    LaunchedEffect(timer) {
        var lastStep = timer.position(System.currentTimeMillis()).step
        while (true) {
            val now = System.currentTimeMillis()
            PluginTimerState.now = now
            val pos = timer.position(now)
            if (pos.step != lastStep) {
                lastStep = pos.step
                PluginTimerState.flashUntil = now + 8000
                playTimerBeep(if (pos.finished) 3 else 2)
            }
            delay(250)
        }
    }
}

/** Bande sous la barre de l'éditeur : appui = pause/reprise, appui long = insérer le temps, croix = arrêt. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PluginTimerBar(onInsert: (String) -> Unit) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val timer = PluginTimerState.timer ?: return
    val now = PluginTimerState.now
    val pos = timer.position(now)
    val flash = pos.finished || now < PluginTimerState.flashUntil
    val label = if (pos.finished) stringResource(R.string.timer_done) else timer.label(pos)
    val time = formatTimer(pos.shownMs, countdown = pos.phase >= 0)
    Surface(
        color = if (flash) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (flash) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).combinedClickable(
                    onLongClick = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        onInsert(time)
                    },
                ) {
                    if (!pos.finished) {
                        timer.toggle(System.currentTimeMillis())
                        PluginTimerState.now = System.currentTimeMillis()
                    }
                }.padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Icon(
                    if (timer.paused) Icons.Filled.Pause else Icons.Filled.Timer,
                    contentDescription = stringResource(if (timer.paused) R.string.timer_resume else R.string.timer_pause),
                    modifier = Modifier.size(18.dp),
                )
                Text("$label  $time", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp))
            }
            IconButton(onClick = { PluginTimerState.timer = null }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.timer_stop), modifier = Modifier.size(18.dp))
            }
        }
    }
}

private fun playTimerBeep(count: Int) {
    runCatching {
        val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
        tone.startTone(if (count >= 3) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_ACK, 600)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tone.release() }, 1000)
    }
}
