package com.zettelium.app.plugin

// Phase d'un minuteur de greffon : [seconds] > 0.
data class TimerPhase(val seconds: Int, val label: String)

// Minuteur demandé par un greffon ({timer: ...}). Sans phase : chronomètre.
// Avec [repeat], les phases reprennent au début (pomodoro).
data class TimerSpec(val title: String, val phases: List<TimerPhase>, val repeat: Boolean)

// Instant affiché : [phase] = -1 pour un chronomètre ; [shownMs] = temps restant de la phase
// (ou écoulé pour un chronomètre) ; [step] change à chaque nouvelle phase.
data class TimerPosition(val phase: Int, val step: Long, val shownMs: Long, val finished: Boolean)

// Minuteur en cours : calculé depuis l'horloge, pas depuis des tics comptés (veille, arrière-plan).
class RunningTimer(val spec: TimerSpec, now: Long) {
    private var accumulatedMs = 0L
    private var runningSince: Long? = now

    val paused: Boolean get() = runningSince == null

    fun elapsed(now: Long): Long = accumulatedMs + (runningSince?.let { now - it } ?: 0L)

    fun toggle(now: Long) {
        val since = runningSince
        if (since == null) runningSince = now else { accumulatedMs += now - since; runningSince = null }
    }

    fun position(now: Long): TimerPosition {
        val elapsed = elapsed(now).coerceAtLeast(0L)
        val phases = spec.phases
        if (phases.isEmpty()) return TimerPosition(-1, 0, elapsed, false)
        val total = phases.sumOf { it.seconds * 1000L }
        if (!spec.repeat && elapsed >= total) return TimerPosition(phases.size - 1, phases.size.toLong(), 0, true)
        val cycle = elapsed / total
        var t = elapsed % total
        for ((i, p) in phases.withIndex()) {
            val ms = p.seconds * 1000L
            if (t < ms) return TimerPosition(i, cycle * phases.size + i, ms - t, false)
            t -= ms
        }
        return TimerPosition(phases.size - 1, cycle * phases.size + phases.size - 1, 0, false)
    }

    // Libellé de la phase courante, sinon titre du minuteur.
    fun label(position: TimerPosition): String =
        spec.phases.getOrNull(position.phase)?.label?.ifBlank { null } ?: spec.title
}

// "m:ss", ou "h:mm:ss" à partir d'une heure. Arrondi au-dessus pour un compte à rebours.
fun formatTimer(ms: Long, countdown: Boolean): String {
    val total = if (countdown) (ms + 999) / 1000 else ms / 1000
    val h = total / 3600
    val m = total / 60 % 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

// Corps de "C\n<repeat>\n<titre>\n<secondes>\t<libellé>..." (voir RUN_SCRIPT).
fun parseTimerSpec(body: String): TimerSpec? {
    val lines = body.split('\n')
    if (lines.size < 2) return null
    val phases = lines.drop(2).take(100).mapNotNull { line ->
        val tab = line.indexOf('\t')
        val seconds = (if (tab < 0) line else line.substring(0, tab)).toIntOrNull() ?: return@mapNotNull null
        if (seconds <= 0) null else TimerPhase(seconds.coerceAtMost(100 * 3600), if (tab < 0) "" else line.substring(tab + 1))
    }
    return TimerSpec(lines[1], phases, lines[0] == "1" && phases.isNotEmpty())
}
