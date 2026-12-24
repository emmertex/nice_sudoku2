package domain

import kotlin.test.*

class PlayResultsTest {
    private fun result(
        id: String, time: Long? = 60_000, source: ResultSource = ResultSource.LIBRARY, board: String = id.substringBefore('#'),
        category: DifficultyCategory = DifficultyCategory.EASY, comparable: Boolean = time != null, at: Long? = 1,
        hints: Int = 0, mistakes: Int = 0, checked: Boolean = true
    ) = GameResult(id, source, board, category, time, comparable, hints, mistakes, checked, at)

    private fun daily(date: String, solvedOn: String = date, attempt: Int = 0) =
        GameResult("daily_$date#$attempt", ResultSource.DAILY, "easy_1", DifficultyCategory.EASY, completedAt = 1, completedOn = solvedOn, dailyDate = date)

    private fun streakOn(today: String, vararg results: GameResult) = streak(results.toList(), CivilDate.parse(today)!!)

    @Test fun aStreakRunsAcrossMonthsYearsAndLeapDays() {
        val days = arrayOf(daily("2027-12-30"), daily("2027-12-31"), daily("2028-01-01"))
        assertEquals(Streak(3, 3), streakOn("2028-01-01", *days))
        assertEquals(Streak(3, 3), streakOn("2028-01-02", *days), "Yesterday's streak is current until today ends")
        assertEquals(Streak(0, 3), streakOn("2028-01-03", *days))
        assertEquals(Streak(3, 3), streakOn("2028-03-01", daily("2028-02-28"), daily("2028-02-29"), daily("2028-03-01")))
        assertEquals(Streak(1, 1), streakOn("2028-03-01", daily("2028-02-28"), daily("2028-03-01")))
    }

    @Test fun onlyTheChallengeOfTheDayCountsAndOnlyOnce() {
        assertEquals(Streak(1, 1), streakOn("2027-01-05", daily("2027-01-05"), daily("2027-01-05", attempt = 1)))
        assertEquals(Streak(0, 0), streakOn("2027-01-05", daily("2027-01-04", solvedOn = "2027-01-05")), "Late")
        assertEquals(Streak(0, 0), streakOn("2027-01-05", daily("2027-01-06", solvedOn = "2027-01-05")), "Clock set back")
        assertEquals(Streak(1, 2), streakOn("2027-01-05", daily("2027-01-01"), daily("2027-01-02"), daily("2027-01-05")))
        assertEquals(Streak(0, 0), streakOn("2027-01-05"))
        assertEquals(Streak(0, 0), streakOn("2027-01-05", result("easy_1#0").copy(completedOn = "2027-01-05")))
    }

    @Test fun aPersonalBestIsStrictlyFasterThanAComparableTime() {
        val earlier = listOf(result("easy_1#0", 60_000), result("easy_2#0", 50_000))
        assertEquals(5_000, improvement(result("easy_3#0", 45_000), earlier))
        assertEquals(1, improvement(result("easy_3#0", 49_999), earlier))
        assertNull(improvement(result("easy_3#0", 50_000), earlier), "Tie")
        assertNull(improvement(result("easy_3#0", 55_000), earlier), "Slower")
        assertNull(improvement(result("easy_3#0", 45_000), emptyList()), "First")
        assertNull(improvement(result("easy_2#0", 40_000), earlier.drop(1)), "Compared with itself")
        assertNull(improvement(result("hard_1#0", 1, category = DifficultyCategory.HARD), earlier), "Other difficulty")
        assertNull(improvement(result("daily_2027-01-01#0", 1, ResultSource.DAILY), earlier), "Other kind")
        assertNull(improvement(result("easy_3#0", 1, comparable = false), earlier))
        assertNull(improvement(result("easy_3#0", null), earlier))
        assertNull(improvement(result("easy_3#0", 45_000), listOf(result("easy_1#0", 60_000, comparable = false))))
    }

    @Test fun ungradedPuzzlesCompareOnlyWithThemselves() {
        fun custom(id: String, time: Long) = result(id, time, ResultSource.CUSTOM, category = DifficultyCategory.CUSTOM)
        assertNull(improvement(custom("custom_2#0", 1), listOf(custom("custom_1#0", 60_000))))
        assertEquals(10_000, improvement(custom("custom_1#1", 50_000), listOf(custom("custom_1#0", 60_000))))
    }

    @Test fun summariesSeparatePuzzlesCompletionsAndTimes() {
        val summary = summarize(listOf(
            result("easy_1#0", 60_000, hints = 2, mistakes = 1),
            result("easy_1#1", 40_000),
            result("easy_2#0", null, checked = false),
            result("easy_3#0", 5, comparable = false, hints = 1)
        ))
        assertEquals(ResultSummary(puzzles = 3, completions = 4, hintRequests = 3, mistakes = 1, checked = 3, timed = 2, bestMs = 40_000, averageMs = 50_000), summary)
        assertEquals(ResultSummary(0, 0, 0, 0, 0, 0, null, null), summarize(emptyList()))
    }

    @Test fun difficultiesAreListedFromEasiestToHardest() {
        val groups = summarizeByCategory(listOf(result("hard_1#0", category = DifficultyCategory.HARD), result("easy_1#0")))
        assertEquals(listOf(DifficultyCategory.EASY, DifficultyCategory.HARD), groups.map { it.first })
    }

    @Test fun recentResultsLeaveOutThoseWithoutADate() {
        val results = listOf(result("a#0", at = 5), result("b#0", at = null), result("c#0", at = 9), result("d#0", at = 7))
        assertEquals(listOf("c#0", "d#0"), recentResults(results, 2).map { it.id })
    }

    @Test fun libraryProgressIgnoresDailyCopiesAndPuzzlesThatAreGone() {
        val results = listOf(result("easy_1#0"), result("easy_1#1"), result("daily_2027-01-01#0", source = ResultSource.DAILY, board = "easy_2"), result("easy_999#0"))
        assertEquals(2, solvedInCatalogue(listOf("easy_1", "easy_2", "easy_3"), results, setOf("easy_3")))
    }

    private fun save(id: String, time: Long = 1000, untracked: Boolean = false, category: DifficultyCategory = DifficultyCategory.EASY, imported: Boolean? = null) =
        SavedGameState(puzzleId = id, puzzleString = "", currentState = "", solution = null, category = category, difficulty = 0f,
            elapsedTimeMs = time, mistakeCount = 0, isCompleted = true, lastPlayedTimestamp = 99, timeUntracked = untracked, importedProgress = imported)

    @Test fun onlyWholeSolveTimesAreComparable() {
        fun of(game: SavedGameState) = resultOf(game, null, null, 0).let { it.timeMs to it.comparable }
        assertEquals(1000L to true, of(save("easy_1")))
        assertEquals(null to false, of(save("easy_1", time = 0)))
        assertEquals(null to false, of(save("easy_1", untracked = true)))
        assertEquals(1000L to false, of(save("custom_1", category = DifficultyCategory.CUSTOM)), "Older imports do not say how they began")
        assertEquals(1000L to true, of(save("custom_1", category = DifficultyCategory.CUSTOM, imported = false)))
        assertEquals(1000L to false, of(save("custom_1", category = DifficultyCategory.CUSTOM, imported = true)))
    }

    @Test fun olderGamesGetNoInventedDateOrPerfectScore() {
        val result = resultOf(save("easy_7"), null, null, 0)
        assertEquals("easy_7#0", result.id)
        assertNull(result.completedAt); assertNull(result.completedOn); assertNull(result.dailyDate)
        assertFalse(result.mistakesChecked)
        val daily = resultOf(save("daily_2027-01-01").copy(boardId = "hard_58"), 5, CivilDate(2027, 1, 2), 0)
        assertEquals(listOf("hard_58", "2027-01-01", "2027-01-02"), listOf(daily.boardId, daily.dailyDate, daily.completedOn))
        assertEquals(ResultSource.DAILY, daily.source)
    }
}
