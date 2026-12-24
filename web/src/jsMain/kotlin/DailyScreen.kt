import domain.CivilDate
import domain.DailySchedule
import domain.ResultSource
import domain.getLocalizedDisplayName
import domain.streak
import kotlinx.html.*
import kotlinx.html.dom.append
import kotlinx.html.js.onChangeFunction
import kotlinx.html.js.onClickFunction
import view.Icon
import view.icon

/** How far the challenge of a date has come. Each has its own icon and wording, so colour is never the only sign. */
internal enum class DayState(val icon: Icon?, val textKey: String) {
    COMPLETED(Icon.CHECK, "ui.daily.completed"),
    IN_PROGRESS(Icon.HALF, "ui.daily.inProgress"),
    MISSED(Icon.RING, "ui.daily.missed"),
    OPEN(null, "ui.daily.missed"),       // Today, not begun
    FUTURE(null, "ui.daily.future")
}

/** Dates whose challenge has a result, on time or late. */
private fun completedDates(): Set<String> =
    PlayHistory.load().list.filter { it.source == ResultSource.DAILY }.mapNotNull { it.dailyDate }.toSet()

private fun SudokuApp.dayState(date: CivilDate, completed: Set<String>): DayState {
    val now = today()
    val saved = if (date > now) null else GameStateManager.loadGame(DailySchedule.saveId(date))
    return when {
        date > now -> DayState.FUTURE
        // Stays completed when the board is restarted
        saved?.isCompleted == true || "$date" in completed -> DayState.COMPLETED
        saved != null -> DayState.IN_PROGRESS
        date == now -> DayState.OPEN
        else -> DayState.MISSED
    }
}

/** The challenge of [date] in a few lines, with the one thing to do about it. Used in the menu, the browser and the calendar. */
internal fun FlowContent.dailyCard(app: SudokuApp, date: CivilDate, inCalendar: Boolean = false) {
    val challenge = DailySchedule.challenge(date) ?: return
    val saved = GameStateManager.loadGame(challenge.saveId)
    val state = app.dayState(date, completedDates())
    val past = date < app.today()
    section("section daily-card") {
        div("daily-card-text") {
            h2 { +localized(if (past) "ui.daily.title" else "ui.daily.today") }
            p("daily-date") { +longDate(date) }
            p("daily-facts") {
                span("category ${challenge.category.name.lowercase()}") { +challenge.category.getLocalizedDisplayName() }
                span("day-state") {
                    state.icon?.let { icon(it) }
                    +localized(state.textKey)
                }
            }
        }
        div("daily-card-actions") {
            button(classes = "daily-play", type = ButtonType.button) {
                attributes["data-key"] = "daily-play"
                +localized(when {
                    saved?.isCompleted == true -> "ui.daily.review"
                    saved != null -> "ui.daily.continue"
                    past -> "ui.daily.practice"
                    else -> "ui.daily.play"
                })
                onClickFunction = { app.openDaily(date) }
            }
            if (!inCalendar) button(classes = "daily-more", type = ButtonType.button) {
                attributes["data-key"] = "daily-calendar"
                +localized("ui.daily.calendar")
                onClickFunction = { app.openScreen(AppScreen.DAILY) }
            } else if (saved != null) button(classes = "daily-more", type = ButtonType.button) {
                attributes["data-key"] = "daily-restart"
                +localized("ui.puzzleBrowser.resetPuzzle")
                onClickFunction = { app.requestRestart(challenge.saveId, openAfter = true) }
            }
        }
        if (inCalendar && past && state != DayState.COMPLETED) p("daily-note") { +localized("ui.daily.practiceNote") }
    }
}

internal fun SudokuApp.renderDaily() {
    val now = today()
    val selected = dailySelected ?: now
    val month = dailyMonth ?: selected.monthStart()
    val completed = completedDates()
    appRoot.append {
        div("sudoku-container daily") {
            attributes["data-screen"] = "daily"
            screenHeader("ui.daily.title", "ui.settings.back") { returnToGame() }
            dailyCard(this@renderDaily, selected, inCalendar = true)
            calendar(this@renderDaily, month, selected, completed)
            section("section") {
                label("toggle-label") {
                    input(InputType.checkBox, classes = "toggle-checkbox") {
                        attributes["data-key"] = "show-streak"
                        checked = showStreak
                        onChangeFunction = {
                            showStreak = !showStreak
                            GameStateManager.setShowStreak(showStreak)
                            render()
                        }
                    }
                    span { +localized("ui.daily.streakShow") }
                }
                if (showStreak) {
                    val days = streak(PlayHistory.load().list, now)
                    p("streak") { +localizedCount("ui.daily.streakCurrent", days.current) }
                    p("streak") { +localizedCount("ui.daily.streakBest", days.best) }
                }
                p("daily-note") { +localized("ui.daily.streakNote") }
            }
        }
    }
}

private fun FlowContent.calendar(app: SudokuApp, month: CivilDate, selected: CivilDate, completed: Set<String>) {
    val now = app.today()
    val first = DailySchedule.FIRST_DATE
    val days = CivilDate.daysInMonth(month.year, month.month)
    // The one date that Tab reaches; the arrow keys go on from there
    val stop = if (selected.monthStart() == month) selected else maxOf(month, first)
    section("section") {
        div("calendar-head") {
            fun turn(icon: Icon, key: String, months: Int, possible: Boolean) = button(classes = "hint-nav-btn${if (possible) "" else " disabled"}", type = ButtonType.button) {
                attributes["aria-label"] = localized(key)
                attributes["data-key"] = key
                if (!possible) attributes["aria-disabled"] = "true"
                icon(icon)
                onClickFunction = { if (possible) app.showMonth(month.monthStart(months)) }
            }
            turn(Icon.PREVIOUS, "ui.daily.previousMonth", -1, month > first.monthStart())
            h2 { id = "calendar-month"; +monthName(month) }
            turn(Icon.NEXT, "ui.daily.nextMonth", 1, month < now.monthStart())
        }
        table("calendar") {
            attributes["role"] = "grid"
            attributes["aria-labelledby"] = "calendar-month"
            thead { tr { for (day in 0..6) th(scope = ThScope.col) { attributes["abbr"] = weekdayName(day, long = true); +weekdayName(day, long = false) } } }
            tbody {
                for (row in 0..(month.weekday + days - 1) / 7) tr {
                    for (column in 0..6) td {
                        attributes["role"] = "gridcell"
                        val number = row * 7 + column - month.weekday + 1
                        if (number in 1..days) {
                            val date = CivilDate(month.year, month.month, number)
                            attributes["aria-selected"] = "${date == selected}"
                            day(app, date, date == selected, date == stop, completed)
                        }
                    }
                }
            }
        }
        ul("calendar-legend") {
            for (state in listOf(DayState.COMPLETED, DayState.IN_PROGRESS, DayState.MISSED)) li {
                icon(state.icon!!)
                +localized(state.textKey)
            }
        }
    }
}

private fun FlowContent.day(app: SudokuApp, date: CivilDate, selected: Boolean, tabStop: Boolean, completed: Set<String>) {
    val challenge = DailySchedule.challenge(date)
    val state = app.dayState(date, completed)
    val today = date == app.today()
    button(classes = "day ${state.name.lowercase()}${if (selected) " selected" else ""}${if (today) " today" else ""}", type = ButtonType.button) {
        attributes["data-key"] = "day-$date"
        attributes["tabindex"] = if (tabStop) "0" else "-1"
        attributes["aria-label"] = listOfNotNull(longDate(date), if (today) localized("ui.daily.today") else null,
            challenge?.takeIf { state != DayState.FUTURE }?.category?.getLocalizedDisplayName(),
            if (challenge == null) null else localized(state.textKey)).joinToString(", ")
        if (today) attributes["aria-current"] = "date"
        if (challenge == null || state == DayState.FUTURE) attributes["disabled"] = "true"
        span("day-number") { +"${date.day}" }
        span("day-mark") { if (challenge != null) state.icon?.let { icon(it) } }
        onClickFunction = { app.selectDay(date) }
    }
}

private fun SudokuApp.showMonth(month: CivilDate) {
    dailyMonth = month
    announce(monthName(month))
    render()
}

/** Show the challenge of [date], or the nearest one there is. */
internal fun SudokuApp.selectDay(date: CivilDate) {
    val now = today()
    val target = date.coerceIn(DailySchedule.FIRST_DATE, maxOf(now, DailySchedule.FIRST_DATE))
    dailySelected = target.takeIf { it != now }
    dailyMonth = null
    focusRequest = "day-$target"
    render()
}

/** Arrow keys move by a day or a week, Home and End within the week, Page Up and Page Down by a month. */
internal fun SudokuApp.handleCalendarKey(key: String, focusedDate: String?): Boolean {
    val date = focusedDate?.let { CivilDate.parse(it) } ?: return false
    val forward = if (kotlinx.browser.document.documentElement?.getAttribute("dir") == "rtl") -1 else 1
    fun sameDay(month: CivilDate) = CivilDate(month.year, month.month, minOf(date.day, CivilDate.daysInMonth(month.year, month.month)))
    selectDay(when (key) {
        "ArrowLeft" -> date.plusDays(-forward)
        "ArrowRight" -> date.plusDays(forward)
        "ArrowUp" -> date.plusDays(-7)
        "ArrowDown" -> date.plusDays(7)
        "Home" -> date.plusDays(-date.weekday)
        "End" -> date.plusDays(6 - date.weekday)
        "PageUp" -> sameDay(date.monthStart(-1))
        "PageDown" -> sameDay(date.monthStart(1))
        else -> return false
    })
    return true
}
