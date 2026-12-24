package view

import HintStage
import SteppedHint
import SudokuApp
import adapter.ExplanationStepDto
import adapter.HintStatus
import adapter.TechniqueMatchInfo
import applyHint
import dismissHints
import domain.learn.TechniqueCatalog
import hintProblem
import i18n.HintStringInterpolation
import kotlinx.html.*
import kotlinx.html.js.onClickFunction
import org.w3c.dom.HTMLElement
import openLearn
import searchHintsAgain
import showHint
import showHintStage
import showHintStep
import localized

/** Hints beside the board: a list, or the explanation of one of them. */
internal fun TagConsumer<HTMLElement>.renderHintSidebar(app: SudokuApp, hints: List<TechniqueMatchInfo>, selectedHint: TechniqueMatchInfo?) {
    aside("hint-sidebar") {
        attributes["aria-label"] = localized("ui.hintPanel.title")
        if (app.showExplanation && selectedHint != null) {
            app.expandedHintIndex = null
            explanationView(app, selectedHint, hints.size)
        } else {
            div("hint-sidebar-header") {
                h2("hint-title") {
                    hintFocusTarget()
                    +localized("ui.hintPanel.title")
                }
                if (hints.isNotEmpty()) span("hint-count") { +"(${hints.size})" }
                closeHintsButton(app)
            }
            if (hints.isEmpty()) noHints(app) else div("hint-list") {
                searchProblem(app)
                hints.forEachIndexed { index, hint ->
                    val expanded = app.expandedHintIndex == index
                    div("hint-item${if (index == app.selectedHintIndex) " selected" else ""}${if (expanded) " expanded" else ""}") {
                        button(classes = "hint-item-header", type = ButtonType.button) {
                            attributes["aria-expanded"] = "$expanded"
                            attributes["data-key"] = "hint-$index"
                            span("hint-technique") { +hint.techniqueName }
                            onClickFunction = {
                                app.expandedHintIndex = if (expanded) null else index
                                app.showHint(index)
                            }
                        }
                        if (expanded) {
                            div("hint-item-expanded") {
                                notation(hint, "inline-eureka")
                                button(classes = "hint-explain-btn", type = ButtonType.button) {
                                    +localized("ui.hintPanel.explain")
                                    onClickFunction = {
                                        app.showExplanation = true
                                        app.focusRequest = "hints"
                                        app.showHintStep(0)
                                    }
                                }
                                lessonLink(app, hint)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Hints below the controls: one at a time, with its explanation. */
internal fun TagConsumer<HTMLElement>.renderHintCard(app: SudokuApp, hints: List<TechniqueMatchInfo>, selectedHint: TechniqueMatchInfo?) {
    aside("hint-card") {
        attributes["aria-label"] = localized("ui.hintPanel.title")
        div("hint-card-header") {
            if (hints.size > 1) hintArrow(app, hints.size, -1)
            h2("hint-title") {
                hintFocusTarget()
                span("hint-technique") { +(selectedHint?.techniqueName ?: localized("ui.hintPanel.title")) }
                if (selectedHint != null) span("hint-position") { position("ui.hintPanel.position", app.selectedHintIndex, hints.size) }
            }
            if (hints.size > 1) hintArrow(app, hints.size, 1)
            closeHintsButton(app)
        }
        if (selectedHint == null) noHints(app) else {
            val steps = app.explanationSteps(selectedHint)
            if (steps.size > 1) stepNavigation(app, steps.size)
            div("hint-card-body") {
                attributes["tabindex"] = "0"  // Scrollable by keyboard
                attributes["data-key"] = "hint-body"
                searchProblem(app)
                explanationStep(app, selectedHint, steps)
                notation(selectedHint, "inline-eureka")
                lessonLink(app, selectedHint)
            }
        }
    }
}

/**
 * One hint, revealed step by step. Until the last step nothing here gives the move away, and until the second nothing
 * names the technique: not the text, nor any label or tooltip.
 */
internal fun TagConsumer<HTMLElement>.renderSteppedHint(app: SudokuApp, stepped: SteppedHint, total: Int, sidebar: Boolean) {
    val stage = app.hintStage
    val index = stepped.stages.indexOf(stage)
    aside("${if (sidebar) "hint-sidebar" else "hint-card"} stepped") {
        attributes["aria-label"] = localized("ui.hintPanel.title")
        div("hint-card-header") {
            if (total > 1) hintArrow(app, total, -1)
            h2("hint-title") {
                hintFocusTarget()
                span("hint-technique") { +localized("ui.hintPanel.title") }
                if (total > 1) span("hint-position") { position("ui.hintPanel.position", app.selectedHintIndex, total) }
            }
            if (total > 1) hintArrow(app, total, 1)
            closeHintsButton(app)
        }
        div("explanation-nav stepped-nav") {
            steppedButton("learn-btn", "ui.progressive.less", "hint-less", index > 0) { app.showHintStage(stepped.stages[index - 1]) }
            span("step-indicator") { position("ui.hintPanel.step", index, stepped.stages.size) }
            steppedButton("learn-btn main", "ui.progressive.more", "hint-more", index < stepped.stages.lastIndex) { app.showHintStage(stepped.stages[index + 1]) }
        }
        div("hint-card-body") {
            attributes["tabindex"] = "0"
            attributes["data-key"] = "hint-body"
            searchProblem(app)
            // What has been said stays on show, the newest first
            for (shown in stepped.stages.take(index + 1).reversed()) div("hint-stage") {
                h3("step-title") { +stepped.title(shown) }
                p("step-description") { +stepped.text(shown) }
                if (shown == HintStage.MOVE) {
                    button(classes = "learn-btn main", type = ButtonType.button) {
                        attributes["data-key"] = "hint-apply"
                        attributes["aria-describedby"] = "hint-apply-note"
                        +localized("ui.progressive.apply")
                        onClickFunction = { app.applyHint(stepped) }
                    }
                    p("hint-note") {
                        id = "hint-apply-note"
                        +localized("ui.progressive.applyDesc")
                    }
                    if (stepped.pattern == null) notation(stepped.hint, "inline-eureka")
                }
            }
            div("learn-actions") {
                steppedButton("learn-btn", "ui.progressive.tryIt", "hint-try", true) { app.dismissHints() }
                if (stage >= HintStage.TECHNIQUE) lessonLink(app, stepped.hint)
            }
        }
    }
}

private fun FlowContent.steppedButton(classes: String, labelKey: String, key: String, enabled: Boolean, action: () -> Unit) {
    button(classes = "$classes${if (enabled) "" else " disabled"}", type = ButtonType.button) {
        attributes["data-key"] = key
        if (!enabled) attributes["aria-disabled"] = "true"
        +localized(labelKey)
        onClickFunction = { if (enabled) action() }
    }
}

/** Opens the lesson or guide entry for the technique of [hint], if the guide has one. */
private fun FlowOrInteractiveOrPhrasingContent.lessonLink(app: SudokuApp, hint: TechniqueMatchInfo) {
    val entry = TechniqueCatalog.ofSolver(hint.techniqueName) ?: return
    button(classes = "learn-btn lesson-link", type = ButtonType.button) {
        attributes["data-key"] = "hint-lesson"
        icon(Icon.LEARN)
        +localized("ui.progressive.lesson")
        onClickFunction = { app.openLearn(entry.id, fromHint = true) }
    }
}

private fun TagConsumer<HTMLElement>.explanationView(app: SudokuApp, hint: TechniqueMatchInfo, total: Int) {
    val steps = app.explanationSteps(hint)
    div("explanation-view") {
        div("explanation-view-header") {
            button(classes = "explanation-back-btn", type = ButtonType.button) {
                attributes["data-key"] = "hint-back"
                +localized("ui.hintPanel.back")
                onClickFunction = {
                    app.showExplanation = false
                    app.focusRequest = "hints"
                    app.showHintStep(0)
                }
            }
            span("hint-position") { position("ui.hintPanel.position", app.selectedHintIndex, total) }
            closeHintsButton(app)
        }
        div("explanation-step-content") {
            attributes["tabindex"] = "0"
            attributes["data-key"] = "hint-body"
            h2("hint-title explanation-technique-name") {
                hintFocusTarget()
                +hint.techniqueName
            }
            p("explanation-technique-desc") { +HintStringInterpolation.interpolate(hint.description) }
            notation(hint, "explanation-eureka")
            explanationStep(app, hint, steps)
            lessonLink(app, hint)
        }
        if (steps.size > 1) stepNavigation(app, steps.size)
    }
}

internal fun SudokuApp.explanationSteps(hint: TechniqueMatchInfo): List<ExplanationStepDto> =
    hint.explanationSteps.ifEmpty { generateFallbackExplanationSteps(hint) }

private fun TagConsumer<HTMLElement>.explanationStep(app: SudokuApp, hint: TechniqueMatchInfo, steps: List<ExplanationStepDto>) {
    val step = steps.getOrNull(app.explanationStepIndex)
    if (step != null) h3("step-title") { +HintStringInterpolation.interpolate(step.title) }
    div("step-description") {
        renderInteractiveDescription(app, HintStringInterpolation.interpolate(step?.description ?: hint.description), hint)
    }
}

private fun TagConsumer<HTMLElement>.stepNavigation(app: SudokuApp, total: Int) {
    val current = app.explanationStepIndex
    div("explanation-nav") {
        arrowButton("explanation-nav-btn", "ui.hintPanel.previousStep", "step-previous", forward = false, enabled = current > 0) { app.showHintStep(current - 1) }
        span("step-indicator") { position("ui.hintPanel.step", current, total) }
        arrowButton("explanation-nav-btn", "ui.hintPanel.nextStep", "step-next", forward = true, enabled = current < total - 1) { app.showHintStep(current + 1) }
    }
}

private fun FlowContent.hintArrow(app: SudokuApp, total: Int, change: Int) {
    val target = app.selectedHintIndex + change
    val key = if (change > 0) "nextHint" else "previousHint"
    arrowButton("hint-nav-btn", "ui.hintPanel.$key", key, forward = change > 0, enabled = target in 0 until total) { app.showHint(target) }
}

/** Dimmed at either end, but not disabled, so that focus is not lost there. */
private fun FlowContent.arrowButton(classes: String, labelKey: String, key: String, forward: Boolean, enabled: Boolean, action: () -> Unit) {
    button(classes = "$classes${if (enabled) "" else " disabled"}", type = ButtonType.button) {
        attributes["aria-label"] = localized(labelKey)
        attributes["title"] = localized(labelKey)
        attributes["data-key"] = key
        if (!enabled) attributes["aria-disabled"] = "true"
        icon(if (forward) Icon.NEXT else Icon.PREVIOUS)
        onClickFunction = { if (enabled) action() }
    }
}

private fun FlowContent.closeHintsButton(app: SudokuApp) {
    button(classes = "icon-btn hint-close-btn", type = ButtonType.button) {
        attributes["aria-label"] = localized("ui.hintPanel.close")
        attributes["title"] = localized("ui.hintPanel.close")
        attributes["data-key"] = "hint-close"
        icon(Icon.CLOSE)
        onClickFunction = { app.dismissHints() }
    }
}

private fun Tag.position(key: String, index: Int, total: Int) = text(localized(key, "number" to index + 1, "total" to total))

private fun H2.hintFocusTarget() {
    attributes["tabindex"] = "-1"
    attributes["data-key"] = "hints"
}

private fun TagConsumer<HTMLElement>.notation(hint: TechniqueMatchInfo, classes: String) {
    val eureka = hint.eurekaNotation ?: return
    div(classes) {
        attributes["dir"] = "ltr"
        span("eureka-label") { +"Eureka: " }
        span("eureka-notation") { +eureka }
    }
}

private fun FlowContent.noHints(app: SudokuApp) {
    div("hint-empty") {
        when {
            app.gameEngine.hintStatus == HintStatus.LOADING || app.isLoadingHints -> p { +localized("ui.hintPanel.searching") }
            hintProblem(app.gameEngine.hintStatus) != null -> searchProblem(app)
            else -> {
                p { +localized("ui.hintPanel.none") }
                p("hint-loading-subtitle") { +localized("ui.hintPanel.noneDetail") }
            }
        }
    }
}

/** Why there are no hints, or only simple ones, with a button to search again. Nothing is repeated by itself. */
private fun FlowContent.searchProblem(app: SudokuApp) {
    val status = app.gameEngine.hintStatus
    val problem = hintProblem(status) ?: return
    div("hint-problem") {
        p { +problem }
        if (app.gameEngine.getHints().isNotEmpty()) p { +localized("ui.hintStatus.simpleOnly") }
        button(classes = "learn-btn", type = ButtonType.button) {
            attributes["data-key"] = "hint-retry"
            +localized(if (status == HintStatus.STALE) "ui.hintStatus.again" else "ui.hintStatus.retry")
            onClickFunction = { app.searchHintsAgain() }
        }
    }
}

/**
 * Generate fallback explanation steps if backend didn't provide any
 */
internal fun SudokuApp.generateFallbackExplanationSteps(hint: TechniqueMatchInfo): List<ExplanationStepDto> {
    val steps = mutableListOf<ExplanationStepDto>()

    // Step 1: Overview
    steps.add(ExplanationStepDto(
        stepNumber = 1,
        title = "{{hints.common.overview}}",
        description = hint.description,
        highlightCells = hint.highlightCells
    ))

    // Step 2: Eliminations (if any)
    if (hint.eliminations.isNotEmpty()) {
        val elimDesc = hint.eliminations.joinToString("; ") { elim ->
            val cells = elim.cells.map { "R${it/9 + 1}C${it%9 + 1}" }.joinToString(", ")
            "{{hints.common.remove|digit=${elim.digit}|cells=$cells}}"
        }
        steps.add(ExplanationStepDto(
            stepNumber = 2,
            title = "{{hints.common.eliminations}}",
            description = elimDesc,
            highlightCells = hint.eliminations.flatMap { it.cells }
        ))
    }

    // Step 3: Solutions (if any)
    if (hint.solvedCells.isNotEmpty()) {
        val solvedDesc = hint.solvedCells.joinToString("; ") { solved ->
            val cell = "R${solved.cell/9 + 1}C${solved.cell%9 + 1}"
            "{{hints.common.place|digit=${solved.digit}|cell=$cell}}"
        }
        steps.add(ExplanationStepDto(
            stepNumber = steps.size + 1,
            title = "{{hints.common.solution}}",
            description = solvedDesc,
            highlightCells = hint.solvedCells.map { it.cell }
        ))
    }

    return steps
}
