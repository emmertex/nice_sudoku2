package domain

/**
 * A calendar date with no time and no time zone, as printed on a wall calendar.
 *
 * All arithmetic is on whole days, so daylight-saving changes cannot shift a result: a day is never 23 or 25 hours
 * long here. Only the caller knows the clock; it converts "now" to the player's local date once, at the edge.
 */
data class CivilDate(val year: Int, val month: Int, val day: Int) : Comparable<CivilDate> {
    init { require(month in 1..12 && day in 1..daysInMonth(year, month)) { "No such date: $year-$month-$day" } }

    /** Days since 1970-01-01 in the proleptic Gregorian calendar. */
    val epochDay: Int
        get() {
            // Years counted from March, so that the leap day is the last day of the year
            val y = if (month <= 2) year - 1 else year
            val era = y.floorDiv(400)
            val yearOfEra = y - era * 400
            val dayOfYear = (153 * (if (month > 2) month - 3 else month + 9) + 2) / 5 + day - 1
            return era * 146_097 + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear - 719_468
        }

    /** 0 is Monday, 6 is Sunday. */
    val weekday: Int get() = (epochDay + 3).mod(7)

    fun plusDays(days: Int): CivilDate = fromEpochDay(epochDay + days)

    /** The first day of the month [months] away. */
    fun monthStart(months: Int = 0): CivilDate {
        val index = year * 12 + month - 1 + months
        return CivilDate(index.floorDiv(12), index.mod(12) + 1, 1)
    }

    override fun compareTo(other: CivilDate): Int = epochDay.compareTo(other.epochDay)

    /** ISO 8601, for example 2026-12-24. Used in storage, so it must not change. */
    override fun toString(): String =
        "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

    companion object {
        fun fromEpochDay(epochDay: Int): CivilDate {
            val shifted = epochDay + 719_468
            val era = shifted.floorDiv(146_097)
            val dayOfEra = shifted - era * 146_097
            val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
            val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
            val shiftedMonth = (5 * dayOfYear + 2) / 153
            val month = if (shiftedMonth < 10) shiftedMonth + 3 else shiftedMonth - 9
            return CivilDate(yearOfEra + era * 400 + if (month <= 2) 1 else 0, month, dayOfYear - (153 * shiftedMonth + 2) / 5 + 1)
        }

        /** The date written as [text], or null if it is not a real date in the form 2026-12-24. */
        fun parse(text: String): CivilDate? {
            if (!Regex("\\d{4}-\\d{2}-\\d{2}").matches(text)) return null
            val (year, month, day) = text.split('-').map { it.toInt() }
            return if (month in 1..12 && day in 1..daysInMonth(year, month)) CivilDate(year, month, day) else null
        }

        fun daysInMonth(year: Int, month: Int): Int = when (month) {
            2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
            4, 6, 9, 11 -> 30
            else -> 31
        }
    }
}
