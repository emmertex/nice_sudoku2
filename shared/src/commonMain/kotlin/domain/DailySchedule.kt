package domain

/** The puzzle everyone gets on [date]. [boardId] is the stable ID of a bundled library puzzle. */
data class DailyChallenge(val date: CivilDate, val category: DifficultyCategory, val boardId: String) {
    /** Identifies the save of this challenge, apart from the save of the same board in the library. */
    val saveId: String get() = DailySchedule.saveId(date)
}

/**
 * Which bundled puzzle belongs to which date. The result depends on the date and the constants below, and on
 * nothing else: no catalogue, locale, clock, randomness or saved data. DEVELOPMENT.md explains the rules.
 *
 * Published dates must never change. To alter the schedule, or to use puzzles added to the catalogue, append a rule
 * that starts on a future Monday to [rules]; never edit one that has been released. `scripts/check_resources.py`
 * holds a digest of the boards that version 1 refers to.
 */
object DailySchedule {
    /** The first date with a puzzle. A Monday. */
    val FIRST_DATE = CivilDate(2026, 11, 30)

    private const val SAVE_PREFIX = "daily_"

    private class Rule(val version: Int, val from: CivilDate, val pick: (week: Int, weekday: Int) -> Pair<DifficultyCategory, Int>)

    /**
     * Version 1. Difficulty rises through the week, and every week has one puzzle of each day's level. Sundays
     * alternate between Diabolical, of which there are only 30, and a second Tough puzzle.
     */
    private val rules = listOf(Rule(1, FIRST_DATE) { week, weekday ->
        when (weekday) {
            0 -> DifficultyCategory.BEGINNER to step(week, 200, 73)
            1 -> DifficultyCategory.EASY to step(week, 200, 77)
            2 -> DifficultyCategory.MEDIUM to step(week, 200, 83)
            // Three Tough puzzles every two weeks: two Thursdays and one Sunday
            3 -> DifficultyCategory.TOUGH to step(week / 2 * 3 + week % 2, 100, 37)
            4 -> DifficultyCategory.HARD to step(week, 64, 27)
            5 -> DifficultyCategory.EXPERT to step(week, 67, 29)
            else -> if (week % 2 == 0) DifficultyCategory.DIABOLICAL to step(week / 2, 30, 11)
                else DifficultyCategory.TOUGH to step(week / 2 * 3 + 2, 100, 37)
        }
    })

    /**
     * The number of the puzzle at [position] in a walk through IDs 1 to [size]. Because [stride] and [size] have no
     * common factor, every ID comes up once before any repeats. [size] is the number of puzzles in the catalogue
     * when the rule was published, not now.
     */
    private fun step(position: Int, size: Int, stride: Int): Int = (position * stride + stride / 2) % size + 1

    /** The challenge for [date], or null before the first one. Says nothing about whether it may be played yet. */
    fun challenge(date: CivilDate): DailyChallenge? {
        val rule = rules.lastOrNull { it.from <= date } ?: return null
        val days = date.epochDay - rule.from.epochDay
        val (category, number) = rule.pick(days / 7, days % 7)
        return DailyChallenge(date, category, "${category.name.lowercase()}_$number")
    }

    fun saveId(date: CivilDate): String = SAVE_PREFIX + date

    /** The date of a daily save, or null for the ID of any other game. */
    fun dateOf(saveId: String): CivilDate? =
        if (saveId.startsWith(SAVE_PREFIX)) CivilDate.parse(saveId.removePrefix(SAVE_PREFIX)) else null
}
