import domain.learn.*
import kotlinx.html.*
import kotlinx.html.js.onChangeFunction
import kotlinx.html.js.onClickFunction
import org.w3c.dom.HTMLInputElement
import view.Icon
import view.icon

/** The way into a practice session: start one, or go on with the one that was left. */
internal fun FlowContent.sessionCard(app: SudokuApp, records: LearnProgress.Records) {
    val round = PracticeLog.session()
    section("section learn-session") {
        h2 { +localized("ui.practice.title") }
        if (round != null) {
            val number = (round.open ?: round.items.lastIndex) + 1
            p { +localized("ui.practice.resumeAt", "number" to number, "total" to round.items.size) }
            div("learn-actions") {
                textButton("learn-btn main", "ui.practice.resume", "session-resume") { app.resumeSession() }
                textButton("learn-btn", "ui.practice.discard", "session-discard") { app.discardSession(round.id) }
            }
            return@section
        }
        if (PracticeLog.sessionUnreadable()) p { attributes["role"] = "alert"; +localized("ui.practice.unreadable") }
        val beginner = metTechniques(records).isEmpty()
        val plan = PracticePlan(recognition = app.learn.plan.recognition)
        val ready = app.plannedQuestions(plan)
        p {
            +if (ready.isEmpty()) localized("ui.practice.none")
            else if (beginner) localized("ui.practice.beginner", "techniques" to FIRST_TECHNIQUES.joinToString(", ", transform = ::techniqueName))
            else localized("ui.practice.desc")
        }
        div("learn-actions") {
            if (ready.isNotEmpty()) button(classes = "learn-btn main", type = ButtonType.button) {
                attributes["data-key"] = "session-start"
                +localizedCount("ui.practice.start", ready.size)
                onClickFunction = { app.startSession(plan) }
            }
            textButton("learn-btn", "ui.practice.options", "session-options") { app.showLearn(LearnView.Setup) }
        }
    }
}

/** Choose what the next session asks, and see what that will be. */
internal fun FlowContent.sessionSetup(app: SudokuApp) {
    val plan = app.learn.plan
    fun change(next: PracticePlan) {
        app.learn.plan = next
        app.render()
    }
    fun FlowContent.choices(titleKey: String, content: DIV.() -> Unit) {
        section("section") {
            h2 { +localized(titleKey) }
            div("learn-choices") {
                attributes["role"] = "group"
                attributes["aria-label"] = localized(titleKey)
                content()
            }
        }
    }
    titledHeader(localized("ui.practice.title"), "learn-heading") { app.learnBack() }
    choices("ui.practice.size") {
        for (size in PracticePlan.SIZES) option("$size", "size-$size", plan.size == size) { change(plan.copy(size = size)) }
    }
    choices("ui.practice.source") {
        for (source in PracticeSource.entries) option(localized("ui.practice.${source.name.lowercase()}"), "source-${source.name.lowercase()}", plan.source == source) { change(plan.copy(source = source)) }
    }
    val courses = TechniqueCatalog.courses
    if (plan.source == PracticeSource.FAMILY) choices("ui.practice.family") {
        for (family in courses.map { it.family }.distinct())
            option(localized("ui.families.${family.name.lowercase()}"), "family-${family.name.lowercase()}", plan.family == family) { change(plan.copy(family = family)) }
    }
    if (plan.source == PracticeSource.TECHNIQUES) choices("ui.practice.techniques") {
        for (course in courses) {
            val on = course.id in plan.techniques
            option(techniqueName(course.id), "pick-${course.id}", on) { change(plan.copy(techniques = if (on) plan.techniques - course.id else plan.techniques + course.id)) }
        }
    }
    section("section") {
        label("learn-check") {
            input(InputType.checkBox, classes = "toggle-checkbox") {
                attributes["data-key"] = "session-recognition"
                checked = plan.recognition
                onChangeFunction = { change(plan.copy(recognition = (it.target as HTMLInputElement).checked)) }
            }
            span { +localized("ui.practice.recognition") }
        }
        p { +localized("ui.practice.recognitionDesc") }
    }
    val questions = app.plannedQuestions(plan)
    section("section learn-plan") {
        div {
            attributes["role"] = "status"
            when {
                questions.isEmpty() -> p { +localized(if (plan.source == PracticeSource.TECHNIQUES && plan.techniques.isEmpty()) "ui.practice.pickFirst" else "ui.practice.none") }
                else -> {
                    h2 { +localizedCount("ui.practice.planned", questions.size) }
                    if (questions.size < plan.size) p { +localized("ui.practice.short") }
                }
            }
        }
        if (questions.isNotEmpty()) {
            if (plan.recognition) p { +localized("ui.practice.hiddenPlan") }
            else ol("learn-questions") {
                for (question in questions) li {
                    strong { +techniqueName(question.exercise.technique) }
                    +" · ${reasonText(question.reason)}"
                }
            }
            div("learn-actions") {
                button(classes = "learn-btn main", type = ButtonType.button) {
                    attributes["data-key"] = "session-start"
                    +localizedCount("ui.practice.start", questions.size)
                    onClickFunction = { app.startSession() }
                }
            }
        }
    }
}

private val QuestionOutcome.symbol: Icon get() = when (this) {
    QuestionOutcome.ALONE -> Icon.CHECK
    QuestionOutcome.HELPED -> Icon.HINT
    QuestionOutcome.SKIPPED -> Icon.NEXT
}

/** How the session went, and what could come next. Nothing starts by itself. */
internal fun FlowContent.sessionSummary(app: SudokuApp, round: PracticeRound) {
    titledHeader(localized("ui.practice.summary"), "learn-heading") { app.learnBack() }
    section("section") {
        ul("learn-counts learn-totals") {
            for (outcome in QuestionOutcome.entries) li {
                icon(outcome.symbol)
                +localized("ui.practice.counts.${outcome.name.lowercase()}", "count" to round.count(outcome))
            }
        }
        ol("learn-questions") {
            for (item in round.items) li {
                strong { +techniqueName(item.exercise.substringBefore('/')) }
                +" · ${localized("ui.practice.outcomes.${(item.outcome ?: QuestionOutcome.SKIPPED).name.lowercase()}")}"
            }
        }
    }
    val viewed = LearnProgress.load().byId.values.filter { it.viewed }.map { it.id.substringBefore('/') }.toSet()
    suggestedLesson(round, viewed)?.let { technique ->
        section("section") {
            h2 { +localized("ui.practice.nextLesson", "technique" to techniqueName(technique)) }
            p { +techniqueSummary(technique) }
            div("learn-actions") {
                button(classes = "learn-btn main", type = ButtonType.button) {
                    attributes["data-key"] = "session-lesson"
                    +localized("ui.learn.openLesson")
                    onClickFunction = { app.showLearn(LearnView.Lesson(technique)) }
                }
            }
        }
    }
    div("learn-actions") {
        textButton("learn-btn", "ui.practice.again", "session-again") { app.showLearn(LearnView.Setup) }
        textButton("learn-btn", "ui.learn.guide", "session-guide") { app.showLearn(LearnView.Guide) }
        textButton("learn-btn", "ui.learn.returnToGame", "learn-return") { app.leaveLearn() }
    }
}

/** What has been practised, by technique, with what is stored and how to forget it. */
internal fun FlowContent.myPractice(app: SudokuApp, records: LearnProgress.Records) {
    val reviews = PracticeLog.load(records)
    val figures = practiceFigures(records, reviews, app.today())
    fun FlowContent.counts(all: List<PracticeFigures>, total: Int) = ul("learn-counts") {
        li { +localized("ui.practice.tried", "done" to all.sumOf { it.tried }, "total" to total) }
        li { +localized("ui.learn.solvedAlone", "done" to all.sumOf { it.alone }, "total" to total) }
        li { +localized("ui.practice.due", "count" to all.sumOf { it.due }) }
        all.mapNotNull { it.lastOn }.maxOrNull()?.let { li { +localized("ui.practice.last", "date" to shortDate(it)) } }
    }
    section("section learn-progress") {
        h2 { +localized("ui.practice.mine") }
        if (!records.complete || !reviews.complete) p { attributes["role"] = "alert"; +localized("ui.learn.incomplete") }
        if (figures.isEmpty()) p { +localized("ui.practice.mineEmpty") }
        else counts(figures, LearnLibrary.exercises.count { !it.isExample })
        details("learn-basics") {
            if (app.learn.detailsOpen) attributes["open"] = ""
            summary {
                attributes["data-key"] = "practice-details"
                +localized("ui.practice.details")
                // Redrawing must not close it. The click is handled before the browser changes the state
                onClickFunction = { app.learn.detailsOpen = !app.learn.detailsOpen }
            }
            if (figures.isNotEmpty()) ul("learn-figures") {
                for (figure in figures) li {
                    h3 { +techniqueName(figure.technique) }
                    counts(listOf(figure), figure.total)
                }
            }
            p { +localized("ui.practice.mineNote") }
            p { +localized("ui.practice.stored") }
            p { +localized("ui.learn.progressNote") }
            textButton("learn-btn", "ui.learn.reset", "learn-reset") { app.requestLearnReset() }
        }
    }
}
