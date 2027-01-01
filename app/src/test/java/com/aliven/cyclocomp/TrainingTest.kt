package com.aliven.cyclocomp

import com.aliven.cyclocomp.core.Advice
import com.aliven.cyclocomp.core.RideRecord
import com.aliven.cyclocomp.core.TrainingCoach
import com.aliven.cyclocomp.core.TrainingPlanner
import com.aliven.cyclocomp.core.TrainingTarget
import com.aliven.cyclocomp.core.TrainingType
import org.junit.Assert.assertEquals
import org.junit.Test

class TrainingTest {
    private fun ride(km: Double, minutes: Int) =
        RideRecord(0, km * 1000, minutes * 60_000L, 0.0, null, null)

    @Test fun suggestionComesFromUsualSpeedAndMaxHeartRate() {
        val usual = TrainingPlanner.usualSpeedKmh(listOf(ride(20.0, 60), ride(50.0, 55)))
        assertEquals(20.0, usual!!, 0.01) // the 54 km/h one is not a bike ride
        val t = TrainingPlanner.suggest(TrainingType.ENDURANCE, usual, 190)
        assertEquals(20.0, t.minSpeedKmh!!, 0.01)
        assertEquals(143, t.maxHr)
    }

    /** Rides at a steady [kmh] for [seconds] and returns every cue with the second it was said. */
    private fun run(coach: TrainingCoach, kmh: Double, seconds: Int): List<Pair<Int, String>> =
        (0..seconds).mapNotNull { s ->
            coach.update(s * 1000L, s * 1000L, s * kmh / 3.6).cue?.let { s to it }
        }

    private val target = TrainingTarget(TrainingType.ENDURANCE, null, 20.0, 140)

    @Test fun slowRiderIsToldToSpeedUpButNotTooOften() {
        val cues = run(TrainingCoach(target), 15.0, 100)
        assertEquals(listOf(30 to "Speed up", 90 to "Speed up"), cues)
    }

    @Test fun fastEnoughIsOnTargetAndQuiet() {
        val coach = TrainingCoach(target)
        assertEquals(emptyList<Pair<Int, String>>(), run(coach, 21.0, 60))
        assertEquals(Advice.ON_TARGET, coach.update(61_000, 61_000, 61 * 21.0 / 3.6).advice)
    }

    @Test fun fastRiderIsToldToSlowDown() {
        assertEquals(listOf(30 to "Slow down"), run(TrainingCoach(target), 25.0, 60))
    }

    @Test fun distanceIsAnnouncedOnce() {
        val t = TrainingTarget(TrainingType.CUSTOM, 0.1)
        assertEquals(listOf("Training distance reached"), run(TrainingCoach(t), 36.0, 30).map { it.second })
    }
}
