import kotlinx.browser.document
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement

private const val focusableSelector = "button:not([disabled]), a[href], input:not([disabled]), textarea:not([disabled]), select:not([disabled]), summary, [tabindex='0']"

/** A control that can be found again after the screen is redrawn: by its data-key, or else by its position. */
internal data class FocusSpot(val key: String?, val index: Int)

/** What had focus before a render, and which dialogs and screen it was in. */
internal data class FocusState(val spot: FocusSpot?, val dialogs: List<String>, val screen: String?)

internal fun SudokuApp.hasOpenModal(): Boolean = showAboutModal || showHelpModal ||
    showButtonHelpModal || showCompletionModal || showVersionModal || showPuzzleInfoModal ||
    showPresets || confirmRequest != null || nextGameOffer != null

private fun elements(root: Element, selector: String): List<HTMLElement> {
    val nodes = root.querySelectorAll(selector)
    return (0 until nodes.length).mapNotNull { nodes.item(it) as? HTMLElement }
}

private fun focusable(root: Element): List<HTMLElement> = elements(root, focusableSelector)
    .filter { it.asDynamic().getClientRects().length > 0 && it.closest("[inert]") == null }

private fun SudokuApp.dialogs(): List<HTMLElement> = elements(appRoot, ".modal-content")

private fun SudokuApp.screenRoot(): HTMLElement? = appRoot.firstElementChild as? HTMLElement

private fun keyOf(element: Element): String? =
    if (element.classList.contains("cell")) "cell" else element.getAttribute("data-key")

private fun HTMLElement.focusQuietly() { asDynamic().focus(js("({ preventScroll: true })")) }

internal fun SudokuApp.captureFocus(): FocusState {
    val active = document.activeElement
    val root = dialogs().lastOrNull() ?: screenRoot()
    val spot = if (active != null && root != null && root.contains(active) && active != root)
        FocusSpot(keyOf(active), focusable(root).indexOf(active)) else null
    return FocusState(spot, dialogs().map { it.className }, screenRoot()?.getAttribute("data-screen"))
}

private fun SudokuApp.focusSpot(root: Element, spot: FocusSpot): Boolean {
    val targets = focusable(root)
    val target = when (spot.key) {
        null -> targets.getOrNull(spot.index)
        "cell" -> playStart(root)
        else -> root.querySelector("[data-key='${spot.key}']:not([disabled])") as? HTMLElement
    }
    // The control may be gone (a number that was just used up): the grid is where play continues
        ?: playStart(root) ?: return false
    target.focusQuietly()
    return true
}

/** Where play continues: the Resume button of a paused game, or else the current cell. */
private fun playStart(root: Element): HTMLElement? =
    (root.querySelector("[data-key='resume']") ?: root.querySelector(".cell[tabindex='0']")) as? HTMLElement

/** Put focus back after a render, into a dialog that just opened, or on the control that opened one that closed. */
internal fun SudokuApp.restoreFocus(before: FocusState) {
    val dialogs = dialogs()
    val names = dialogs.map { it.className }
    val top = dialogs.lastOrNull()
    dialogs.forEach { dialog ->
        dialog.setAttribute("role", "dialog")
        dialog.setAttribute("aria-modal", "true")
        dialog.setAttribute("aria-label", dialog.querySelector("h1, h2")?.textContent ?: "Dialog")
        dialog.tabIndex = -1
    }
    // Nothing behind the top dialog can be reached or read
    if (top != null) elements(appRoot, "#app > *").filter { !it.contains(top) && !it.classList.contains("storage-warning") }.forEach { it.setAttribute("inert", "") }

    val requested = focusRequest
    focusRequest = null
    val screen = screenRoot()
    val depth = before.dialogs.size
    while (focusReturns.size > names.size && focusReturns.size > depth) focusReturns.removeLast()
    when {
        names.size > depth -> {
            repeat(names.size - depth) { focusReturns.add(if (it == 0) before.spot else null) }
            focusFirst(top!!)
        }
        names.size < depth -> {
            var spot: FocusSpot? = null
            repeat(depth - names.size) { spot = focusReturns.removeLastOrNull() }
            val root = top ?: screen ?: return
            // The control that opened the dialog can be gone with what it was about
            if (!focusSpot(root, spot ?: FocusSpot("cell", -1))) { if (top != null) focusFirst(top) else requested?.let { focusSpot(root, FocusSpot(it, -1)) } }
        }
        top != null -> if (names.last() != before.dialogs.last()) focusFirst(top)
            else before.spot?.let { focusSpot(top, it) } ?: top.focusQuietly()
        screen == null -> {}
        requested != null -> focusSpot(screen, FocusSpot(requested, -1))
        before.screen != null && before.screen != screen.getAttribute("data-screen") -> {
            // A new screen: start at its heading, or back in the game at the control that continues it
            (playStart(screen) ?: screen.querySelector("h1[tabindex]") as? HTMLElement)?.focusQuietly()
        }
        else -> before.spot?.let { focusSpot(screen, it) }
    }
}

private fun focusFirst(dialog: HTMLElement) {
    val start = dialog.querySelector("[data-focus-first]") as? HTMLElement ?: focusable(dialog).firstOrNull() ?: dialog
    start.focusQuietly()
}

internal fun SudokuApp.closeVersionModal() {
    if (changelogContent.isNotBlank() && currentVersion.isNotBlank()) GameStateManager.setLastSeenVersion(currentVersion)
    showVersionModal = false
    render()
}

internal fun SudokuApp.handleDialogKey(key: String, shift: Boolean): Boolean {
    if (!hasOpenModal()) return false
    if (key == "Escape") {
        when {
            confirmRequest != null -> confirmRequest = null
            showPresets -> { dismissPresets(); return true }
            showPuzzleInfoModal -> showPuzzleInfoModal = false
            showVersionModal -> { closeVersionModal(); return true }
            nextGameOffer != null -> nextGameOffer = null
            showCompletionModal -> showCompletionModal = false
            showButtonHelpModal -> showButtonHelpModal = false
            showHelpModal -> showHelpModal = false
            showAboutModal -> showAboutModal = false
        }
        render()
        return true
    }
    if (key == "Tab") {
        val dialog = dialogs().lastOrNull() ?: return false
        val targets = focusable(dialog)
        if (targets.isEmpty()) { dialog.focus(); return true }
        val index = targets.indexOf(document.activeElement)
        if (index < 0 || (shift && index == 0) || (!shift && index == targets.lastIndex)) {
            (if (shift) targets.last() else targets.first()).focus()
            return true
        }
    }
    return false
}
