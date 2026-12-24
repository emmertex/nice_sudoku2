import domain.CivilDate
import i18n.LanguageConfig
import kotlinx.browser.document
import kotlinx.browser.window
import kotlin.js.Date
import kotlin.js.json

/** The date on the player's own calendar. The only place where a clock and a time zone become a date. */
internal fun systemToday(): CivilDate = Date().let { CivilDate(it.getFullYear(), it.getMonth() + 1, it.getDate()) }

// Digits and calendar as elsewhere in the app, in every language
private fun locale(): String = "${LanguageConfig.currentLanguage}-u-ca-gregory-nu-latn"

/** [date] written in the player's language, with the parts that [options] asks for as in Intl.DateTimeFormat. */
private fun written(date: CivilDate, vararg options: Pair<String, String>): String = try {
    // A civil date has no time zone. Midnight UTC, printed as UTC, cannot slip to the day before or after.
    val formatter = js("Intl.DateTimeFormat")(locale(), json(*options, "timeZone" to "UTC"))
    formatter.format(date.epochDay * 86_400_000.0) as String
} catch (e: Throwable) { "$date" }

internal fun longDate(date: CivilDate): String = written(date, "weekday" to "long", "day" to "numeric", "month" to "long", "year" to "numeric")
internal fun shortDate(date: CivilDate): String = written(date, "day" to "numeric", "month" to "short", "year" to "numeric")
internal fun dayAndMonth(date: CivilDate): String = written(date, "day" to "numeric", "month" to "short")
internal fun monthName(date: CivilDate): String = written(date, "month" to "long", "year" to "numeric")

/** The name of [weekday], 0 being Monday. The short one fits above a column of the calendar. */
internal fun weekdayName(weekday: Int, long: Boolean): String {
    // Arabic and Bengali calendars use single letters; their short names are not short
    val short = if (LanguageConfig.currentLanguage in setOf("ar", "bn")) "narrow" else "short"
    return written(CivilDate(2026, 11, 30).plusDays(weekday), "weekday" to if (long) "long" else short)
}

/** A length of time in the player's language: "1h 2m 5s" in English. Whole seconds, rounded down like the clock. */
internal fun writtenDuration(ms: Long): String {
    val seconds = ms / 1000
    val parts = listOf(seconds / 3600 to "hour", seconds / 60 % 60 to "minute", seconds % 60 to "second")
        .dropWhile { (amount, unit) -> amount == 0L && unit != "second" }
    return try {
        parts.joinToString(" ") { (amount, unit) ->
            js("Intl.NumberFormat")(locale(), json("style" to "unit", "unit" to unit, "unitDisplay" to "narrow")).format(amount.toDouble()) as String
        }
    } catch (e: Throwable) {
        parts.joinToString(" ") { (amount, unit) -> "$amount${unit.first()}" }
    }
}

/** The text for [count] of something. [key] holds one form for each plural category of the language. */
internal fun localizedCount(key: String, count: Int): String {
    val language = LanguageConfig.currentLanguage
    val category = try { js("new Intl.PluralRules(language)").select(count) as String } catch (e: Throwable) { "other" }
    return localized("$key.$category", "count" to count)
}

private const val DATE_CHECK_MS = 600_000

/** Look at the date again at midnight, and every ten minutes in case the device slept or changed its clock or time zone. */
internal fun SudokuApp.watchDate() {
    val now = Date()
    val midnight = Date(now.getFullYear(), now.getMonth(), now.getDate() + 1)  // Also right on days of 23 or 25 hours
    val wait = (midnight.getTime() - now.getTime() + 50).coerceIn(50.0, DATE_CHECK_MS.toDouble())
    window.setTimeout({
        refreshToday()
        watchDate()
    }, wait.toInt())
}

/**
 * Redraw a screen that shows today's puzzle once the date has changed. The game screen is never touched: an open
 * puzzle keeps its own date. [returned] is true when the player comes back to this tab, where another tab may have
 * added results meanwhile.
 */
internal fun SudokuApp.refreshToday(returned: Boolean = false) {
    val date = today()
    val shows = when (currentScreen) {
        AppScreen.GAME, AppScreen.IMPORT_EXPORT, AppScreen.LEARN, AppScreen.REVIEW -> false
        AppScreen.DAILY, AppScreen.PROGRESS -> returned || date != renderedToday
        AppScreen.SETTINGS, AppScreen.PUZZLE_BROWSER -> date != renderedToday
    }
    // Typed text would be lost; the next check gets another chance
    if (shows && document.activeElement?.tagName?.lowercase() !in setOf("input", "textarea")) render()
}
