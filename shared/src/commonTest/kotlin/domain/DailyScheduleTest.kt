package domain

import kotlin.test.*

class DailyScheduleTest {
    private fun date(text: String) = assertNotNull(CivilDate.parse(text), text)

    /** Published. If one of these fails the schedule has changed for players: fix the schedule, not the test. */
    @Test fun publishedDatesKeepTheirPuzzles() {
        val published = mapOf(
            "2026-11-30" to "beginner_37", "2026-12-01" to "easy_39", "2026-12-02" to "medium_42",
            "2026-12-03" to "tough_19", "2026-12-04" to "hard_14", "2026-12-05" to "expert_15",
            "2026-12-06" to "diabolical_6", "2026-12-07" to "beginner_110", "2026-12-08" to "easy_116",
            "2026-12-09" to "medium_125", "2026-12-10" to "tough_56", "2026-12-11" to "hard_41",
            "2026-12-12" to "expert_44", "2026-12-13" to "tough_93", "2026-12-24" to "tough_67",
            "2026-12-31" to "tough_41", "2027-01-01" to "hard_58", "2027-02-28" to "diabolical_12",
            "2027-03-01" to "beginner_186", "2028-02-29" to "easy_44", "2028-03-01" to "medium_37",
            "2030-12-31" to "easy_40"
        )
        assertEquals(published, published.mapValues { (day, _) -> DailySchedule.challenge(date(day))!!.boardId })
    }

    @Test fun thereIsNothingBeforeTheFirstDate() {
        assertNull(DailySchedule.challenge(date("2026-11-29")))
        assertEquals(0, DailySchedule.FIRST_DATE.weekday)
    }

    @Test fun everyWeekHasTheSameBalance() {
        for (week in 0 until 200) {
            val categories = (0..6).map { DailySchedule.challenge(DailySchedule.FIRST_DATE.plusDays(week * 7 + it))!!.category.name }
            assertEquals(listOf("BEGINNER", "EASY", "MEDIUM", "TOUGH", "HARD", "EXPERT", if (week % 2 == 0) "DIABOLICAL" else "TOUGH"), categories)
        }
    }

    @Test fun noBoardComesBackWithinFourHundredDays() {
        val last = mutableMapOf<String, Int>()
        for (day in 0 until 3000) {
            val board = DailySchedule.challenge(DailySchedule.FIRST_DATE.plusDays(day))!!.boardId
            last.put(board, day)?.let { assertTrue(day - it > 400, "$board after ${day - it} days") }
        }
    }

    @Test fun onlyDailySaveIdsHaveADate() {
        val day = date("2028-02-29")
        assertEquals("daily_2028-02-29", DailySchedule.saveId(day))
        assertEquals(day, DailySchedule.dateOf("daily_2028-02-29"))
        for (id in listOf("easy_1", "custom_1", "daily_", "daily_2027-02-29", "daily_2027-2-1", "2028-02-29")) assertNull(DailySchedule.dateOf(id), id)
    }

    @Test fun civilDatesCrossMonthsYearsAndLeapDays() {
        assertEquals(0, CivilDate(1970, 1, 1).epochDay)
        assertEquals(21243, CivilDate(2028, 2, 29).epochDay)
        for ((from, to) in listOf("2026-12-31" to "2027-01-01", "2028-02-28" to "2028-02-29", "2028-02-29" to "2028-03-01",
            "2027-02-28" to "2027-03-01", "2100-02-28" to "2100-03-01", "2027-03-27" to "2027-03-28")) {
            assertEquals(to, "${date(from).plusDays(1)}")
            assertEquals(from, "${date(to).plusDays(-1)}")
        }
        for (day in -200_000..200_000 step 97) assertEquals(day, CivilDate.fromEpochDay(day).epochDay)
        assertEquals("2026-12-01", "${date("2027-01-31").monthStart(-1)}")
        assertEquals("2028-01-01", "${date("2027-12-05").monthStart(1)}")
        assertEquals(3, date("2026-12-24").weekday)
        for (text in listOf("2027-02-29", "2026-13-01", "2026-00-10", "2026-04-31", "26-04-01", "")) assertNull(CivilDate.parse(text), text)
    }
}
