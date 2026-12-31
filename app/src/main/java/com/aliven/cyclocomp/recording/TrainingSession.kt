package com.aliven.cyclocomp.recording

import com.aliven.cyclocomp.core.CoachState
import com.aliven.cyclocomp.core.TrainingCoach
import com.aliven.cyclocomp.core.TrainingTarget
import com.aliven.cyclocomp.core.TrainingType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class TrainingProgress(val target: TrainingTarget, val coach: CoachState, val hr: Int?)

/** The training target of the current ride. Ticked by [RideService], so it works with the screen off. */
object TrainingSession {
    private var coach: TrainingCoach? = null

    private val _progress = MutableStateFlow<TrainingProgress?>(null)
    val progress: StateFlow<TrainingProgress?> = _progress

    fun set(target: TrainingTarget) {
        if (target.type == TrainingType.FREE) return clear()
        coach = TrainingCoach(target)
        _progress.value = TrainingProgress(target, CoachState(remainingKm = target.distanceKm), null)
    }

    fun clear() {
        coach = null
        _progress.value = null
    }

    /** Returns what to say aloud now, if anything. */
    fun tick(snap: RideSnapshot): String? {
        val c = coach ?: return null
        val p = _progress.value ?: return null
        if (snap.status != RideStatus.RECORDING) return null
        val hr = HeartRate.current()
        val state = c.update(System.currentTimeMillis(), snap.movingMs, snap.distanceM, hr)
        _progress.value = TrainingProgress(p.target, state, hr)
        return state.cue
    }
}
