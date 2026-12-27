package com.nuvio.tv.livetv.sports

import com.nuvio.tv.core.today.TodayHttp
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class F1ResultsTest {
    private val answers = mapOf(
        "sessions" to """[{"session_key":20,"session_name":"Race","session_type":"Race","meeting_key":7,"date_start":"2026-07-05T14:00:00+00:00"}]""",
        "session_result" to """[{"driver_number":4,"position":2,"gap_to_leader":2.5,"dnf":false},{"driver_number":44,"position":null,"dnf":true},
            {"driver_number":1,"position":1,"duration":5400.5,"gap_to_leader":0},{"driver_number":9,"position":3,"gap_to_leader":"+1 LAP"}]""",
        "drivers" to """[{"driver_number":1,"full_name":"Max VERSTAPPEN","team_name":"Red Bull Racing"},{"driver_number":4,"full_name":"Lando NORRIS","team_name":"McLaren"}]""",
        "starting_grid" to """[{"driver_number":1,"position":8,"session_key":12},{"driver_number":1,"position":3,"session_key":18},{"driver_number":4,"position":1,"session_key":18}]""",
        "stints" to """[{"driver_number":1,"stint_number":2,"compound":"HARD"},{"driver_number":1,"stint_number":1,"compound":"MEDIUM"}]""",
        "pit" to """[{"driver_number":1,"lap_number":20,"stop_duration":2.3,"lane_duration":22.1},{"driver_number":4,"lap_number":21,"stop_duration":null}]""",
        "laps" to """[{"driver_number":1,"lap_number":50,"lap_duration":81.327},{"driver_number":1,"lap_number":51,"lap_duration":82.0},{"driver_number":4,"lap_number":2,"lap_duration":null}]"""
    )

    @Test
    fun aFinishedRace() = runBlocking {
        val asked = mutableListOf<String>()
        val race = F1Results(pauseMs = 0) { url -> asked += url; answers.getValue(url.substringAfter("/v1/").substringBefore('?')) }.of(1_783_260_000_000).single()
        assertTrue(asked.first(), asked.first().startsWith("https://api.openf1.org/v1/sessions?session_type=Race&date_start%3E=2026-"))
        assertEquals(
            listOf(
                F1Finish(1, "Max Verstappen", "Red Bull Racing", "1:30:00.500", 3, 1, listOf("M", "H")),
                F1Finish(2, "Lando Norris", "McLaren", "+2.500", 1, 1, emptyList()),
                F1Finish(3, "#9", "", "+1 LAP", null, 0, emptyList()),
                F1Finish(null, "#44", "", "DNF", null, 0, emptyList())
            ), race.finishes
        )
        assertEquals(listOf(F1Lap("Max Verstappen", 50, 81.327)), race.laps)
        assertEquals(listOf(F1Stop("Max Verstappen", 20, 2.3)), race.stops)
        assertEquals("1:21.327", F1Results.lapTime(81.327))
    }

    @Test
    fun nothingFoundIsEmptyAndRefusedThrows() {
        assertTrue(runBlocking { F1Results(0) { throw TodayHttp.Refused(404) }.of(0) }.isEmpty())
        assertThrows(IOException::class.java) { runBlocking { F1Results(0) { throw TodayHttp.Refused(401) }.of(0) } }
    }
}
