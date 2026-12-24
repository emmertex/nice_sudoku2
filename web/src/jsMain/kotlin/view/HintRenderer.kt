package view

import SudokuApp
import adapter.ExplanationStepDto
import adapter.TechniqueMatchInfo
import dismissHints
import i18n.HintStringInterpolation
import kotlinx.html.*
import kotlinx.html.js.onClickFunction
import org.w3c.dom.HTMLElement
import showHint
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
                explanationStep(app, selectedHint, steps)
                notation(selectedHint, "inline-eureka")
            }
        }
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
            app.isLoadingHints -> p { +localized("ui.hintPanel.searching") }
            !app.isBackendAvailable -> p { +localized("ui.hintPanel.offline") }
            else -> {
                p { +localized("ui.hintPanel.none") }
                p("hint-loading-subtitle") { +localized("ui.hintPanel.noneDetail") }
            }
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
