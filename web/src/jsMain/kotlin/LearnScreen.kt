import domain.DifficultyCategory
import domain.getLocalizedDisplayName
import domain.learn.*
import i18n.LanguageConfig
import kotlinx.browser.document
import kotlinx.html.*
import kotlinx.html.dom.append
import kotlinx.html.js.onClickFunction
import kotlinx.html.js.onInputFunction
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.asList
import view.Icon
import view.icon

// ---- What is marked on the board ----

/** The part a cell or candidate plays in what is being explained. The name is also its CSS class. */
internal enum class Role { PATTERN, LOOKALIKE, PLACE, REMOVE }

/**
 * Everything marked on a lesson board. The board, its cell names and the list beside it are all drawn from this, so
 * they always say the same.
 */
internal class BoardMarks(
    val area: List<House> = emptyList(),
    val cover: List<House> = emptyList(),
    val cells: Map<Int, Role> = emptyMap(),
    val digits: Map<Mark, Role> = emptyMap(),
    val chosen: Set<Mark> = emptySet(),
    /** Lines of text that say what is marked. */
    val legend: List<String> = emptyList()
)

private fun legendLine(key: String, value: String) = localized("ui.learn.legend.$key", "value" to value)

/** What to mark for [pattern]. The [cover]ed houses and the [effects] are only added when the text speaks of them. */
internal fun patternMarks(pattern: Pattern, at: Position, cover: Boolean = false, effects: Boolean = false, chosen: Set<Mark> = emptySet()): BoardMarks {
    val digits = pattern.cells.flatMap { cell -> pattern.digits.filter { at.has(cell, it) }.map { Mark(cell, it) } }.associateWith { Role.PATTERN }.toMutableMap()
    if (effects) {
        pattern.placements.associateWithTo(digits) { Role.PLACE }
        pattern.eliminations.associateWithTo(digits) { Role.REMOVE }
    }
    val affected = if (cover) pattern.covers else emptyList()
    return BoardMarks(pattern.houses, affected,
        pattern.cells.associateWith { if (effects && pattern.placements.isNotEmpty()) Role.PLACE else Role.PATTERN }, digits, chosen,
        buildList {
            if (pattern.houses.isNotEmpty()) add(legendLine("area", houseNames(pattern.houses)))
            if (affected.isNotEmpty()) add(legendLine("cover", houseNames(affected)))
            if (isWing(pattern.technique)) {
                fun holder(cell: Int) = localized("ui.learn.legend.digitsIn", "digits" to at.candidates[cell].sorted().joinToString(", "), "cells" to cellRef(cell))
                add(legendLine("hinge", holder(pattern.cells.first())))
                add(legendLine("pincers", pattern.cells.drop(1).joinToString("; ", transform = ::holder)))
            } else add(legendLine("pattern", localized("ui.learn.legend.digitsIn", "digits" to joinDigits(pattern.digits), "cells" to cellRefs(pattern.cells))))
            if (effects && pattern.placements.isNotEmpty()) add(legendLine("place", markList(pattern.placements)))
            if (effects && pattern.eliminations.isNotEmpty()) add(legendLine("remove", markList(pattern.eliminations)))
        })
}

internal fun lessonMarks(exercise: Exercise, step: LessonStep): BoardMarks {
    val pattern = exercise.pattern()
    val at = exercise.position()
    return when (step) {
        LessonStep.LOOK -> when {
            // Where to begin: the hinge of a wing, the digit of a fish, or a house
            isWing(exercise.technique) -> BoardMarks(cells = mapOf(pattern.cells.first() to Role.PATTERN),
                legend = listOf(legendLine("hinge", cellRef(pattern.cells.first()))))
            exercise.technique == "x-wing" -> {
                val places = (0..80).filter { at.has(it, pattern.digits.single()) }
                BoardMarks(digits = places.associate { Mark(it, pattern.digits.single()) to Role.PATTERN },
                    legend = listOf(localized("ui.learn.legend.digitsIn", "digits" to pattern.digits.single(), "cells" to cellRefs(places))))
            }
            else -> exercise.scope.house!!.house.let { BoardMarks(area = listOf(it), legend = listOf(legendLine("area", houseName(it)))) }
        }
        LessonStep.PATTERN -> patternMarks(pattern, at)
        LessonStep.WHY -> patternMarks(pattern, at, cover = true)
        LessonStep.MOVE -> patternMarks(pattern, at, cover = true, effects = true)
        LessonStep.TRAP -> exercise.nearMiss!!.let { miss ->
            val house = listOfNotNull(miss.house?.house)
            // Whether a cell sees both pincers can only be judged with the wing in view
            val wing = if (isWing(exercise.technique)) patternMarks(pattern, at) else BoardMarks()
            BoardMarks(area = house, cells = wing.cells + miss.cells.associateWith { Role.LOOKALIKE },
                digits = wing.digits + miss.cells.flatMap { cell -> miss.digits.filter { at.has(cell, it) }.map { Mark(cell, it) } }.associateWith { Role.LOOKALIKE },
                legend = wing.legend + house.map { legendLine("area", houseName(it)) } +
                    legendLine("lookalike", localized("ui.learn.legend.digitsIn", "digits" to joinDigits(miss.digits), "cells" to cellRefs(miss.cells))))
        }
    }
}

internal fun lessonStepTitle(step: LessonStep): String = localized("ui.learn.step" + step.name.lowercase().replaceFirstChar { it.uppercase() })

internal fun lessonStepText(exercise: Exercise, step: LessonStep): String {
    val pattern = exercise.pattern()
    val at = exercise.position()
    fun lesson(name: String) = filled(LearnLibrary.text("lessons.${exercise.technique}.$name"),
        patternValues(pattern, at) + exercise.nearMiss?.let(::missValues).orEmpty())
    return when (step) {
        LessonStep.LOOK -> lesson("look")
        LessonStep.PATTERN -> patternText(pattern, at)
        LessonStep.WHY -> lesson("why")
        LessonStep.TRAP -> lesson("trap")
        LessonStep.MOVE -> moveText(pattern.placements, pattern.eliminations)
    }
}

/** Why the answer of an exercise is right, without listing it. */
internal fun explanationText(exercise: Exercise): String {
    val pattern = exercise.pattern()
    val at = exercise.position()
    return patternText(pattern, at) + " " + filled(LearnLibrary.text("lessons.${exercise.technique}.why"), patternValues(pattern, at))
}

internal fun answerText(session: PracticeSession): String =
    if (session.answer.isEmpty()) localized("ui.learn.answerEmpty") else localized("ui.learn.answer", "value" to markList(session.answer))

// ---- Screens ----

internal fun SudokuApp.renderLearn() {
    val view = learn.view
    val shown = if (LearnLibrary.ready) view else LearnView.Guide
    appRoot.append {
        div("sudoku-container learn") {
            attributes["data-screen"] = when (shown) {
                LearnView.Guide -> "learn"
                is LearnView.Lesson -> "learn-lesson"
                is LearnView.Practice -> "learn-practice"
            }
            when (shown) {
                LearnView.Guide -> guide(this@renderLearn, view != LearnView.Guide)
                is LearnView.Lesson -> lesson(this@renderLearn, shown)
                is LearnView.Practice -> practice(this@renderLearn, shown)
            }
        }
    }
    if (shown == LearnView.Guide) filterGuide(learn.query)
}

private fun FlowContent.textButton(classes: String, labelKey: String, key: String, available: Boolean = true, action: () -> Unit) {
    button(classes = "$classes${if (available) "" else " disabled"}", type = ButtonType.button) {
        attributes["data-key"] = key
        if (!available) attributes["aria-disabled"] = "true"
        +localized(labelKey)
        onClickFunction = { if (available) action() }
    }
}

/** [waiting] means that a lesson was asked for and its files are on their way. */
private fun FlowContent.guide(app: SudokuApp, waiting: Boolean) {
    val records = LearnProgress.load()
    titledHeader(localized("ui.learn.title"), "learn-heading") { app.learnBack() }
    p("learn-intro") { +localized("ui.learn.intro") }
    if (!LearnLibrary.ready) div("section learn-loading") {
        attributes["role"] = "status"
        p { +localized(if (LearnLibrary.failed) "ui.learn.unavailable" else "ui.learn.loading") }
        if (LearnLibrary.failed) textButton("learn-btn", "ui.learn.retry", "learn-retry") {
            LearnLibrary.load { if (app.currentScreen == AppScreen.LEARN) app.render() }
            app.render()
        }
    }
    if (waiting && !LearnLibrary.failed) return
    if (LearnLibrary.ready) {
        details("section learn-basics") {
            summary { h2 { +localized("ui.learn.basics") } }
            for (topic in listOf("houses", "marks", "eliminations")) {
                h3 { +LearnLibrary.text("basics.$topic.title") }
                p { +LearnLibrary.text("basics.$topic.text") }
            }
        }
        section("section learn-review") {
            div {
                h2 { +localized("ui.learn.review") }
                p { +localized(if (reviewPool(records).isEmpty()) "ui.learn.reviewEmpty" else "ui.learn.reviewDesc") }
            }
            if (reviewPool(records).isNotEmpty()) textButton("learn-btn", "ui.learn.practise", "review") { app.reviewMixed() }
        }
    }
    div("learn-search") {
        label {
            htmlFor = "learn-search"
            +localized("ui.learn.search")
        }
        input(InputType.search) {
            id = "learn-search"
            attributes["data-key"] = "learn-search"
            attributes["autocomplete"] = "off"
            value = app.learn.query
            onInputFunction = {
                app.learn.query = (it.target as HTMLInputElement).value
                filterGuide(app.learn.query)
            }
        }
        p("learn-found") { attributes["role"] = "status" }
    }
    for ((tier, entries) in TechniqueCatalog.entries.groupBy { it.tier }) section("section learn-tier") {
        h2 { span("category ${tier.name.lowercase()}") { +DifficultyCategory.valueOf(tier.name).getLocalizedDisplayName() } }
        for ((family, techniques) in entries.groupBy { it.family }) div("learn-family") {
            h3 { +localized("ui.families.${family.name.lowercase()}") }
            ul { for (entry in techniques) li { techniqueEntry(app, entry, records) } }
        }
    }
    section("section learn-progress") {
        h2 { +localized("ui.learn.progressTitle") }
        if (!records.complete) p { attributes["role"] = "alert"; +localized("ui.learn.incomplete") }
        p { +localized("ui.learn.progressNote") }
        textButton("learn-btn", "ui.learn.reset", "learn-reset") { app.requestLearnReset() }
    }
}

private fun LI.techniqueEntry(app: SudokuApp, entry: TechniqueEntry, records: LearnProgress.Records) {
    val name = techniqueName(entry.id)
    attributes["data-search"] = (listOf(name, entry.english, techniqueSummary(entry.id), localized("ui.families.${entry.family.name.lowercase()}")) +
        entry.solverNames.map { it.replace('_', ' ') }).joinToString(" ").lowercase()
    h4 {
        attributes["tabindex"] = "-1"
        attributes["data-key"] = "technique-${entry.id}"
        +name
        if (LanguageConfig.currentLanguage != "en" && !name.contains(entry.english, ignoreCase = true)) span("learn-english") {
            attributes["lang"] = "en"
            attributes["dir"] = "ltr"
            +entry.english
        }
    }
    p { +techniqueSummary(entry.id) }
    if (!entry.course) {
        p("learn-kind") { +localized("ui.learn.referenceOnly") }
        return
    }
    val exercises = LearnLibrary.practice(entry.id)
    val solved = exercises.map(records::of)
    p("learn-kind") {
        icon(Icon.LEARN)
        +localized("ui.learn.hasLesson")
    }
    if (exercises.isEmpty()) return
    val alone = solved.count { it.alone }
    ul("learn-counts") {
        if (records.byId["${entry.id}/${Exercise.EXAMPLE}"]?.viewed == true) li { icon(Icon.CHECK); +localized("ui.learn.viewed") }
        li { +localized("ui.learn.solvedAlone", "done" to alone, "total" to exercises.size) }
        solved.count { it.helped && !it.alone }.takeIf { it > 0 }?.let { li { +localized("ui.learn.solvedHelped", "count" to it) } }
    }
    div("learn-actions") {
        for ((key, action) in listOf<Pair<String, () -> Unit>>("openLesson" to { app.showLearn(LearnView.Lesson(entry.id)) }, "practise" to { app.practise(entry.id) }))
            button(classes = "learn-btn", type = ButtonType.button) {
                attributes["data-key"] = if (key == "practise") "practise-${entry.id}" else "lesson-${entry.id}"
                attributes["aria-label"] = "${localized("ui.learn.$key")}: $name"
                +localized("ui.learn.$key")
                onClickFunction = { action() }
            }
    }
}

/** Hide what does not match. Works on the page as it is, so that nothing is redrawn while the player types. */
private fun filterGuide(query: String) {
    val root = document.querySelector(".learn") as? HTMLElement ?: return
    val words = query.lowercase().split(' ', '-').filter { it.isNotBlank() }
    fun all(within: HTMLElement, selector: String) = within.querySelectorAll(selector).asList().map { it as HTMLElement }
    fun hide(element: HTMLElement, hidden: Boolean) { if (hidden) element.setAttribute("hidden", "") else element.removeAttribute("hidden") }
    val entries = all(root, "[data-search]")
    if (entries.isEmpty()) return
    entries.forEach { entry -> hide(entry, words.any { it !in entry.getAttribute("data-search")!!.replace('-', ' ') }) }
    all(root, ".learn-family").forEach { hide(it, all(it, "[data-search]:not([hidden])").isEmpty()) }
    all(root, ".learn-tier").forEach { hide(it, all(it, ".learn-family:not([hidden])").isEmpty()) }
    val shown = entries.count { !it.hasAttribute("hidden") }
    root.querySelector(".learn-found")?.textContent =
        if (shown == 0) localized("ui.learn.noneFound") else localizedCount("ui.learn.found", shown)
}

private fun FlowContent.lesson(app: SudokuApp, view: LearnView.Lesson) {
    val exercise = LearnLibrary.example(view.technique) ?: return
    val step = LessonStep.entries[view.step]
    val marks = lessonMarks(exercise, step)
    titledHeader(techniqueName(view.technique), "learn-heading") { app.learnBack() }
    div("learn-stage") {
        board(app, exercise, marks)
        div("learn-panel") {
            div("learn-nav") {
                textButton("learn-btn", "ui.learn.back", "lesson-back", view.step > 0) { app.showLessonStep(view.step - 1) }
                span("step-indicator") { +localized("ui.hintPanel.step", "number" to view.step + 1, "total" to LessonStep.entries.size) }
                textButton("learn-btn main", "ui.learn.next", "lesson-next", view.step < LessonStep.entries.lastIndex) { app.showLessonStep(view.step + 1) }
            }
            div("learn-text") {
                h2 { +lessonStepTitle(step) }
                p { +lessonStepText(exercise, step) }
                // The two are easily mixed up, so both lessons tell them apart
                if (step == LessonStep.WHY && view.technique in setOf("pointing", "claiming")) p("learn-compare") { +LearnLibrary.text("compare") }
            }
            legend(marks)
            div("learn-actions") {
                textButton("learn-btn", "ui.learn.resetExample", "lesson-reset", view.step > 0) { app.showLessonStep(0) }
                textButton("learn-btn${if (step == LessonStep.MOVE) " main" else ""}", "ui.learn.practise", "lesson-practise") { app.practise(view.technique) }
                textButton("learn-btn", "ui.learn.returnToGame", "learn-return") { app.leaveLearn() }
            }
            source(exercise)
        }
    }
}

private fun FlowContent.legend(marks: BoardMarks) {
    if (marks.legend.isEmpty()) return
    div("learn-legend") {
        h3 { +localized("ui.learn.legend.title") }
        ul { for (line in marks.legend) li { +line } }
    }
}

private fun FlowContent.source(exercise: Exercise) {
    val (category, number) = exercise.source.puzzleId.split('_')
    val puzzle = "${DifficultyCategory.valueOf(category.uppercase()).getLocalizedDisplayName()} \u2066#$number\u2069"
    p("learn-source") { +localized("ui.learn.source", "puzzle" to puzzle, "author" to exercise.source.attribution) }
}

private fun FlowContent.practice(app: SudokuApp, view: LearnView.Practice) {
    val session = view.session
    val exercise = session.exercise
    val known = session.revealed || session.solved
    val marks = when {
        session.explained -> patternMarks(exercise.pattern(), exercise.position(), cover = true, effects = known, chosen = if (session.solved) emptySet() else session.answer)
        else -> BoardMarks(area = listOfNotNull(exercise.scope.house?.house), chosen = session.answer)
    }
    titledHeader(techniqueName(exercise.technique), "learn-heading") { app.learnBack() }
    div("learn-stage practice") {
        div("learn-ask") {
            p("learn-count") {
                val number = exercise.id.substringAfter('/')
                +if (view.mixed) localized("ui.learn.review")
                else localized("ui.learn.exercise", "number" to number, "total" to LearnLibrary.practice(exercise.technique).size)
            }
            p("learn-question") {
                attributes["tabindex"] = "-1"
                attributes["data-key"] = "learn-question"
                +askText(exercise)
            }
        }
        board(app, exercise, marks, session)
        div("learn-panel") {
            if (!session.solved) {
                digits(app, session)
                p("learn-how") { +localized(if (exercise.places) "ui.learn.howPlace" else "ui.learn.howRemove") }
            }
            p("learn-answer") { +answerText(session) }
            val feedback = session.verdict?.let { verdictText(it, session) } ?: if (session.revealed)
                moveText(exercise.answers.first(), exercise.places) + " " + localized("ui.feedback.revealed") else null
            if (feedback != null) div("learn-feedback${if (session.solved) " right" else ""}") {
                attributes["tabindex"] = "-1"
                attributes["data-key"] = "learn-feedback"
                icon(if (session.solved) Icon.CHECK else Icon.HINT)
                p { +feedback }
            }
            div("learn-actions") {
                if (session.solved) {
                    textButton("learn-btn main", "ui.learn.another", "learn-another") { app.anotherExercise() }
                    textButton("learn-btn", "ui.learn.tryAgain", "learn-again") { app.retryExercise() }
                } else {
                    textButton("learn-btn main", "ui.learn.submit", "learn-submit") { app.submitAnswer() }
                    textButton("learn-btn", "ui.controls.undo", "learn-undo", session.canUndo) { app.undoAnswer() }
                    textButton("learn-btn", "ui.learn.clear", "learn-clear", session.answer.isNotEmpty()) { app.clearAnswer() }
                }
            }
            if (session.explained) div("learn-text") {
                h2 { +localized("ui.learn.stepWhy") }
                p { +explanationText(exercise) }
            }
            if (session.explained) legend(marks)
            div("learn-actions") {
                if (!session.explained) textButton("learn-btn", "ui.learn.showWhy", "learn-why") { app.explainExercise() }
                if (!known) textButton("learn-btn", "ui.learn.reveal", "learn-reveal") { app.revealAnswer() }
                if (!session.solved) textButton("learn-btn", "ui.learn.another", "learn-another") { app.anotherExercise() }
                textButton("learn-btn", "ui.learn.returnToGame", "learn-return") { app.leaveLearn() }
            }
            source(exercise)
        }
    }
}

/** The digits, with those that are no candidates of the current cell dimmed. */
private fun FlowContent.digits(app: SudokuApp, session: PracticeSession) {
    val cell = app.learn.cursor
    val at = session.exercise.position()
    div("number-pad") {
        attributes["role"] = "group"
        attributes["aria-label"] = "${localized("ui.buttonHelp.numberPads")}, ${cellRef(cell)}"
        attributes["dir"] = "ltr"
        for (digit in 1..9) {
            val chosen = Mark(cell, digit) in session.answer
            val possible = at.has(cell, digit)
            button(classes = "num-btn${if (chosen) " primary" else ""}${if (possible) "" else " disabled"}", type = ButtonType.button) {
                attributes["data-key"] = "digit-$digit"
                attributes["aria-pressed"] = "$chosen"
                if (!possible) attributes["aria-disabled"] = "true"
                span("digit") { +"$digit" }
                if (chosen) icon(if (session.exercise.places) Icon.CHECK else Icon.CLOSE)
                onClickFunction = { app.chooseDigit(digit) }
            }
        }
    }
}

/** The position of [exercise] with [marks]. Cells can be chosen only while there is a [session] to answer. */
private fun FlowContent.board(app: SudokuApp, exercise: Exercise, marks: BoardMarks, session: PracticeSession? = null) {
    val at = exercise.position()
    val area = marks.area.flatMap { it.cells }.toSet()
    val cover = marks.cover.flatMap { it.cells }.toSet() - area
    div("sudoku-grid-container learn-board") {
        attributes["dir"] = "ltr"
        div("sudoku-grid") {
            attributes["role"] = "grid"
            attributes["aria-label"] = localized("ui.learn.board")
            if (session == null) attributes["aria-readonly"] = "true"
            for (row in 0..8) div("sudoku-row") {
                attributes["role"] = "row"
                for (cell in row * 9..row * 9 + 8) {
                    val value = at.values[cell]
                    val role = marks.cells[cell]
                    val current = app.learn.cursor == cell
                    div(listOfNotNull("cell", "given".takeIf { exercise.givens[cell] != '0' }, "solved".takeIf { value != 0 && exercise.givens[cell] == '0' },
                        "mark-area".takeIf { cell in area }, "mark-cover".takeIf { cell in cover }, role?.let { "mark-${it.name.lowercase()}" },
                        "selected".takeIf { session != null && current }).joinToString(" ")) {
                        attributes["role"] = "gridcell"
                        attributes["tabindex"] = if (current) "0" else "-1"
                        if (session != null) attributes["aria-selected"] = "$current"
                        attributes["aria-label"] = learnCellName(exercise, at, cell, marks, session != null && exercise.places)
                        if (value != 0) span("cell-value") { +"$value" } else div("candidates") {
                            attributes["aria-hidden"] = "true"  // They are in the cell's name
                            for (digit in 1..9) {
                                val mark = Mark(cell, digit)
                                val chosen = if (mark in marks.chosen) " chosen" + (if (exercise.places) " mark-place" else " mark-remove") else null
                                span("candidate" + (if (digit in at.candidates[cell]) "" else " hidden") +
                                    (chosen ?: marks.digits[mark]?.let { " mark-${it.name.lowercase()}" }.orEmpty())) { +"$digit" }
                            }
                        }
                        if (session != null) onClickFunction = {
                            app.learn.cursor = cell
                            app.focusRequest = "cell"
                            app.render()
                        }
                    }
                }
            }
        }
    }
}

/** What a screen reader says for a cell of a lesson or exercise, including how it is marked. */
private fun learnCellName(exercise: Exercise, at: Position, cell: Int, marks: BoardMarks, places: Boolean): String {
    val value = at.values[cell]
    fun digits(role: Role) = marks.digits.filter { it.key.cell == cell && it.value == role }.keys.map { it.digit }
    val chosen = marks.chosen.filter { it.cell == cell }.map { it.digit }
    return listOfNotNull(
        localized("ui.a11y.cell", "row" to cell / 9 + 1, "column" to cell % 9 + 1),
        when {
            value == 0 -> localized("ui.a11y.empty")
            exercise.givens[cell] != '0' -> localized("ui.a11y.given", "digit" to value)
            else -> "$value"
        },
        if (value == 0) localized("ui.a11y.marks", "digits" to joinDigits(at.candidates[cell])) else null,
        when (marks.cells[cell]) {
            Role.PATTERN, Role.PLACE -> localized("ui.learn.cell.pattern")
            Role.LOOKALIKE -> localized("ui.learn.cell.lookalike")
            else -> null
        },
        digits(Role.PLACE).firstOrNull()?.let { localized("ui.learn.cell.place", "digit" to it) },
        digits(Role.REMOVE).takeIf { it.isNotEmpty() }?.let { localized("ui.learn.cell.remove", "digits" to joinDigits(it)) },
        chosen.takeIf { it.isNotEmpty() }?.let {
            if (places) localized("ui.learn.cell.chosenPlace", "digit" to it.first()) else localized("ui.learn.cell.chosenRemove", "digits" to joinDigits(it))
        }
    ).joinToString(", ")
}
