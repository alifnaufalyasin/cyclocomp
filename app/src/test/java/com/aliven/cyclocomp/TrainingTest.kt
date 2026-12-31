package com.aliven.cyclocomp

import com.aliven.cyclocomp.core.Advice
import com.aliven.cyclocomp.core.HeartRateMeasurement
import com.aliven.cyclocomp.core.RideRecord
import com.aliven.cyclocomp.core.TrackJournal
import com.aliven.cyclocomp.core.TrackPoint
import com.aliven.cyclocomp.core.TrainingCoach
import com.aliven.cyclocomp.core.TrainingPlanner
import com.aliven.cyclocomp.core.TrainingTarget
import com.aliven.cyclocomp.core.TrainingType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    private fun run(coach: TrainingCoach, kmh: Double, hr: Int?, seconds: Int): List<Pair<Int, String>> =
        (0..seconds).mapNotNull { s ->
            coach.update(s * 1000L, s * 1000L, s * kmh / 3.6, hr).cue?.let { s to it }
        }

    private val target = TrainingTarget(TrainingType.ENDURANCE, null, 20.0, 140)

    @Test fun slowRiderIsToldToSpeedUpButNotTooOften() {
        val cues = run(TrainingCoach(target), 15.0, 120, 100)
        assertEquals(listOf(30 to "Speed up", 90 to "Speed up"), cues)
    }

    @Test fun highHeartRateWinsOverSpeed() {
        val coach = TrainingCoach(target)
        val cues = run(coach, 15.0, 160, 20)
        assertEquals(listOf(15 to "Heart rate 160. Ease off"), cues)
        assertEquals(Advice.EASE_OFF, coach.update(21_000, 21_000, 90.0, 160).advice)
    }

    @Test fun distanceIsAnnouncedOnce() {
        val t = TrainingTarget(TrainingType.CUSTOM, 0.1)
        assertEquals(listOf("Training distance reached"), run(TrainingCoach(t), 36.0, null, 30).map { it.second })
    }

    @Test fun parsesHeartRateValues() {
        assertEquals(72, HeartRateMeasurement.parse(byteArrayOf(0, 72)))
        assertEquals(150, HeartRateMeasurement.parse(byteArrayOf(1, 150.toByte(), 0)))
        assertNull(HeartRateMeasurement.parse(byteArrayOf(0, 0)))
        assertNull(HeartRateMeasurement.parse(byteArrayOf(1, 80)))
    }

    @Test fun journalKeepsHeartRate() {
        val p = TrackPoint(1000, 1.0, 2.0, hr = 133)
        assertEquals(133, TrackJournal.decode(listOf(TrackJournal.encode(p)))[0][0].hr)
    }
}
