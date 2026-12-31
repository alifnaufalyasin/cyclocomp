package com.aliven.cyclocomp.core

import kotlin.math.roundToInt

/**
 * What a training ride aims for. [speedFactor] is applied to the rider's usual speed and [hrPercent]
 * (of maximum heart rate) is the ceiling to stay under. These are common rules of thumb, not medical advice.
 */
enum class TrainingType(val label: String, val speedFactor: Double?, val hrPercent: Int?) {
    FREE("Free ride", null, null),
    RECOVERY("Recovery", 0.85, 65),
    ENDURANCE("Endurance", 1.0, 75),
    TEMPO("Tempo", 1.08, 85),
    CUSTOM("Custom", null, null),
}

data class TrainingTarget(
    val type: TrainingType,
    val distanceKm: Double? = null,
    val minSpeedKmh: Double? = null,
    val maxHr: Int? = null,
)

object TrainingPlanner {
    const val DEFAULT_SPEED_KMH = 18.0

    /** Average moving speed of the last few real rides. Very short or implausibly fast ones are ignored. */
    fun usualSpeedKmh(records: List<RideRecord>): Double? {
        val rides = records.filter { it.distanceM >= 2000 && it.movingMs > 0 }
            .filter { it.distanceM / (it.movingMs / 1000.0) * 3.6 in 8.0..40.0 }
            .sortedBy { it.startMs }
            .takeLast(5)
        if (rides.isEmpty()) return null
        return rides.sumOf { it.distanceM } / (rides.sumOf { it.movingMs } / 1000.0) * 3.6
    }

    fun suggest(type: TrainingType, usualKmh: Double?, maxHr: Int): TrainingTarget {
        val usual = usualKmh ?: DEFAULT_SPEED_KMH
        return TrainingTarget(
            type = type,
            minSpeedKmh = type.speedFactor?.let { (usual * it * 2).roundToInt() / 2.0 },
            maxHr = type.hrPercent?.let { (maxHr * it / 100.0).roundToInt() },
        )
    }
}

enum class Advice { NO_DATA, ON_TARGET, SPEED_UP, EASE_OFF }

data class CoachState(
    val advice: Advice = Advice.NO_DATA,
    /** Speed averaged over the last seconds, so one slow corner does not count. */
    val speedKmh: Double? = null,
    val remainingKm: Double? = null,
    /** Something to say aloud now, or null. */
    val cue: String? = null,
)

/**
 * Compares the ride with its target. Call [update] about once a second while recording. Heart rate over
 * the limit always wins over speed: the rider is never told to speed up while the heart rate is too high.
 */
class TrainingCoach(private val target: TrainingTarget) {
    private val samples = ArrayDeque<Pair<Long, Double>>() // moving time, distance
    private var wrong = Advice.ON_TARGET
    private var wrongSinceMs = 0L
    private var lastCueMs: Long? = null
    private var doneSaid = false

    fun update(nowMs: Long, movingMs: Long, distanceM: Double, hr: Int?): CoachState {
        samples.addLast(movingMs to distanceM)
        while (samples.size > 1 && movingMs - samples[1].first >= WINDOW_MS) samples.removeFirst()
        val (t0, d0) = samples.first()
        val speed = if (movingMs - t0 >= MIN_WINDOW_MS) (distanceM - d0) / ((movingMs - t0) / 1000.0) * 3.6 else null

        val maxHr = target.maxHr
        val minSpeed = target.minSpeedKmh
        val advice = when {
            maxHr != null && hr != null && hr > maxHr -> Advice.EASE_OFF
            minSpeed != null && speed != null && speed < minSpeed -> Advice.SPEED_UP
            (minSpeed != null && speed != null) || (maxHr != null && hr != null) -> Advice.ON_TARGET
            else -> Advice.NO_DATA
        }
        val remaining = target.distanceKm?.let { (it - distanceM / 1000.0).coerceAtLeast(0.0) }

        if (advice != wrong) {
            wrong = advice
            wrongSinceMs = nowMs
        }
        var cue: String? = null
        if (remaining == 0.0 && !doneSaid) {
            doneSaid = true
            cue = "Training distance reached"
        } else if ((advice == Advice.SPEED_UP || advice == Advice.EASE_OFF) &&
            nowMs - wrongSinceMs >= HOLD_MS && lastCueMs.let { it == null || nowMs - it >= REPEAT_MS }
        ) {
            lastCueMs = nowMs
            cue = if (advice == Advice.EASE_OFF) "Heart rate $hr. Ease off" else "Speed up"
        }
        return CoachState(advice, speed, remaining, cue)
    }

    companion object {
        const val WINDOW_MS = 30_000L
        const val MIN_WINDOW_MS = 15_000L
        const val HOLD_MS = 15_000L
        const val REPEAT_MS = 60_000L
    }
}

/** The standard Bluetooth Heart Rate Measurement value: a flags byte, then an 8 or 16 bit rate. */
object HeartRateMeasurement {
    fun parse(data: ByteArray): Int? {
        if (data.size < 2) return null
        val wide = data[0].toInt() and 1 == 1
        if (wide && data.size < 3) return null
        val bpm = (data[1].toInt() and 0xFF) + if (wide) (data[2].toInt() and 0xFF) shl 8 else 0
        return bpm.takeIf { it in 30..240 }
    }
}
