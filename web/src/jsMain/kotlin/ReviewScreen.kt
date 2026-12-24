import domain.CivilDate
import domain.learn.*
import domain.review.*
import kotlinx.html.*
import kotlinx.html.dom.append
import kotlinx.html.js.onClickFunction
import view.Icon
import view.icon

/** What to mark for [moment] at [stage]: nothing that the text of the stage does not say. */
internal fun stageMarks(moment: Moment, stage: ReviewStage): BoardMarks {
    val pattern = moment.pattern
    val single = pattern.placements.isNotEmpty()
    val area = BoardMarks(area = listOfNotNull(moment.house), legend = listOfNotNull(moment.house?.let { legendLine("area", houseName(it)) }))
    return when (stage) {
        ReviewStage.QUESTION -> area
        ReviewStage.AREA -> if (moment.house != null) area else startMarks(pattern, moment.at)
        // Marking the one place of a digit would give the move away. A cell with one candidate is only found, not solved
        ReviewStage.PATTERN -> if (pattern.technique == "hidden-single") area else patternMarks(pattern, moment.at)
        ReviewStage.WHY, ReviewStage.MOVE -> {
            val marks = patternMarks(pattern, moment.at, cover = true, effects = stage == ReviewStage.MOVE)
            if (!single) marks else marks.with(cells = moment.evidence.associateWith { Role.BLOCKER },
                legend = listOf(localized("ui.replay.blockers", "value" to cellRefs(moment.evidence.sorted()))))
        }
    }
}

/** The candidates of the rules take the place of the player's notes from the stage that speaks of candidates. */
private fun showsRules(moment: Moment, stage: ReviewStage) = stage >= ReviewStage.PATTERN || stage == ReviewStage.AREA && moment.house == null

internal fun SudokuApp.renderReview() {
    val replay = review.replay
    appRoot.append {
        div("sudoku-container learn review") {
            attributes["data-screen"] = "review"
            titledHeader(localized("ui.replay.title"), "review-heading") { leaveReview() }
            if (replay == null) p { +localized("ui.replay.gone") } else stage(this@renderReview, replay)
        }
    }
}

private fun FlowContent.stage(app: SudokuApp, replay: Replay) {
    val state = app.review
    val timeline = replay.timeline
    val moment = state.current
    val board = replay.board(state.position)
    val next = replay.steps.getOrNull(state.position)
    // At a moment, what came next is only told at the end, so that nothing is given away
    val showsNext = moment == null || state.stage == ReviewStage.MOVE
    val marks = (moment?.let { stageMarks(it, state.stage) } ?: BoardMarks()).let { if (!showsNext || next == null) it else
        it.with(next = next.cells, legend = listOf(localized("ui.replay.nextCells", "value" to cellRefs(next.cells.sorted())))) }
    val rules = moment != null && showsRules(moment, state.stage)

    div("learn-stage practice") {
        div("learn-ask") {
            p("review-puzzle") {
                strong { +puzzleName(timeline) }
                +(listOf(attemptText(timeline)) + listOfNotNull(timeline.completedOn?.let { CivilDate.parse(it) }?.let(::shortDate))).joinToString(" · ", prefix = " · ")
            }
            if (timeline.partial) p("learn-count") { +localized("ui.replay.partial") }
            if (timeline.cut) p("learn-count") { +localized("ui.replay.cut") }
        }
        board(timeline.givens, if (rules) moment!!.at else board.notes(), marks, state.cursor, localized("ui.replay.board"))
        div("learn-panel") {
            positions(app, replay)
            if (moment != null) coached(app, replay, moment)
            else div("learn-text") {
                h2 { +localized("ui.replay.next") }
                if (replay.hints.any { it.first == state.position }) p { +localized("ui.replay.askedHere") }
                p { +nextText(replay, state.position) }
            }
            if (rules) p("learn-how") { +localized("ui.replay.rules") }
            legend(marks)
            momentList(app, replay)
            div("learn-actions") {
                textButton("learn-btn", if (state.fromGame) "ui.replay.backToGame" else "ui.replay.backToList", "review-leave") { app.leaveReview() }
                textButton("learn-btn", "ui.replay.delete", "review-delete") { app.requestDeleteReview() }
            }
        }
    }
}

private fun FlowContent.positions(app: SudokuApp, replay: Replay) {
    val position = app.review.position
    val last = replay.steps.size
    fun FlowContent.jump(name: String, target: Int, vararg icons: Icon) {
        val available = target in 0..last && target != position
        button(classes = "learn-btn${if (available) "" else " disabled"}", type = ButtonType.button) {
            attributes["data-key"] = "review-$name"
            attributes["aria-label"] = localized("ui.replay.$name")
            attributes["title"] = localized("ui.replay.$name")
            if (!available) attributes["aria-disabled"] = "true"
            icons.forEach { icon(it) }
            onClickFunction = { if (available) app.showPosition(target) }
        }
    }
    div("review-nav") {
        attributes["role"] = "group"
        attributes["aria-label"] = localized("ui.replay.moves")
        jump("first", 0, Icon.FIRST)
        jump("previous", position - 1, Icon.PREVIOUS)
        span("step-indicator") { +app.positionText(replay) }
        jump("following", position + 1, Icon.NEXT)
        jump("last", last, Icon.LAST)
    }
}

/** One moment: a question first, and as much of the answer as the player asks for. */
private fun FlowContent.coached(app: SudokuApp, replay: Replay, moment: Moment) {
    val stage = app.review.stage
    div("learn-text") {
        p("learn-count") { +reasonText(moment, replay) }
        h2 {
            attributes["tabindex"] = "-1"
            attributes["data-key"] = "review-text"
            +stageTitle(stage)
        }
        p { +stageText(moment, stage) }
        if (stage == ReviewStage.MOVE) {
            h2 { +localized("ui.replay.next") }
            p { +nextText(replay, moment.position) }
            if (moment.taken) p { +localized("ui.replay.same") }
            else if (moment.reason == MomentReason.AVAILABLE) p { +localized("ui.replay.alternative") }
        }
    }
    div("learn-actions") {
        textButton("learn-btn main", "ui.progressive.more", "review-more", stage != ReviewStage.MOVE) { app.showReviewStage(ReviewStage.entries[stage.ordinal + 1]) }
        textButton("learn-btn", "ui.progressive.less", "review-less", stage != ReviewStage.QUESTION) { app.showReviewStage(ReviewStage.entries[stage.ordinal - 1]) }
        textButton("learn-btn", "ui.replay.hide", "review-hide", stage != ReviewStage.QUESTION) { app.showReviewStage(ReviewStage.QUESTION) }
    }
    if (stage >= ReviewStage.WHY) div("learn-actions") {
        for ((key, name, action) in listOf<Triple<String, String, () -> Unit>>(
            Triple("ui.learn.openLesson", "lesson", { app.lessonFromReview(moment.technique) }),
            Triple("ui.learn.practise", "practise", { app.practiseFromReview(moment.technique) })))
            button(classes = "learn-btn", type = ButtonType.button) {
                attributes["data-key"] = "review-$name"
                icon(if (name == "lesson") Icon.LEARN else Icon.NOTES)
                +"${localized(key)}: ${techniqueName(moment.technique)}"
                onClickFunction = { action() }
            }
    }
}

private fun FlowContent.momentList(app: SudokuApp, replay: Replay) {
    val moments = app.review.moments
    div("learn-text") {
        h2 { +localized("ui.replay.moments") }
        if (moments == null) p { +localized("ui.replay.looking") }
        else if (moments.isEmpty()) p { +app.noMomentsText() }
        else div("learn-choices") {
            attributes["role"] = "group"
            attributes["aria-label"] = localized("ui.replay.moments")
            moments.forEachIndexed { index, moment ->
                option(localized("ui.replay.moment", "number" to moment.position, "reason" to localized("ui.replay.short.${moment.reason.name.lowercase()}")),
                    "moment-$index", index == app.review.moment) { app.showMoment(index) }
            }
        }
    }
}

/** The solves that can still be looked back at, on the Progress screen. */
internal fun FlowContent.retainedReviews(app: SudokuApp) {
    val reviews = ReviewStore.load()
    section("section reviews") {
        h2 {
            attributes["tabindex"] = "-1"
            attributes["data-key"] = "reviews"
            +localized("ui.replay.listTitle")
        }
        if (reviews.list.isEmpty()) p("progress-note") { +localized("ui.replay.listEmpty") }
        else ol("recent") {
            for (timeline in reviews.list) li("review-entry") {
                div {
                    strong { +puzzleName(timeline) }
                    div("recent-facts") {
                        span { +attemptText(timeline) }
                        timeline.completedOn?.let { CivilDate.parse(it) }?.let { span { +shortDate(it) } }
                        if (timeline.partial || timeline.cut) span { +localized("ui.replay.partialShort") }
                    }
                }
                button(classes = "learn-btn", type = ButtonType.button) {
                    attributes["data-key"] = "review-${timeline.id}"
                    attributes["aria-label"] = "${localized("ui.replay.open")}: ${puzzleName(timeline)}, ${attemptText(timeline)}"
                    +localized("ui.replay.open")
                    onClickFunction = { app.openReview(timeline.id) }
                }
            }
        }
        if (!ReviewStore.enabled()) p("progress-note") { +localized("ui.replay.isOff") }
        if (reviews.unreadable > 0) p("progress-note") { +localized("ui.replay.unreadable", "count" to reviews.unreadable) }
        p("progress-note") { +localized("ui.replay.kept", "count" to ReviewStore.MOST) }
        if (reviews.list.isNotEmpty() || reviews.unreadable > 0) button(classes = "clear-stats-btn", type = ButtonType.button) {
            attributes["data-key"] = "delete-reviews"
            +localized("ui.replay.deleteAll")
            onClickFunction = { app.requestDeleteReviews() }
        }
    }
}
