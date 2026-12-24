import kotlinx.browser.document
import kotlinx.browser.window
import kotlin.math.floor
import org.w3c.dom.HTMLElement

/**
 * The board measured in 1/900ths of its edge. The CSS (as `--u`) and the chain diagram both use these numbers, so
 * cells, pencil marks and lines stay aligned at every size.
 */
internal object BoardGeometry {
    const val SIZE = 900
    const val PAD = 6
    const val GAP = 3
    const val BOX_GAP = 12
    const val CELL = 94
    const val CELL_PAD = 2

    /** Leading edge of row or column [index]. */
    fun cellStart(index: Int): Int = PAD + index * (CELL + GAP) + index / 3 * (BOX_GAP - GAP)

    fun cellCentre(index: Int): Double = cellStart(index) + CELL / 2.0

    /** Centre of pencil mark slot [slot] (0-2) in row or column [index]. */
    fun markCentre(index: Int, slot: Int): Int =
        cellStart(index) + CELL_PAD + (CELL - 2 * CELL_PAD) * (2 * slot + 1) / 6
}

/**
 * Where the parts of the game screen go. This is the only place that decides; the stylesheet has a class for each
 * outcome and no size queries of its own for the game screen.
 *
 * @property side board on the left, everything else beside it: short, wide windows such as a phone on its side or a
 *   desktop at high zoom
 * @property hintSidebar hints get their own column; otherwise they are a card below the controls
 */
internal data class LayoutChoice(val side: Boolean, val hintSidebar: Boolean)

private const val MAX_BOARD = 900.0
private const val STACK_CHROME = 260.0     // header, controls and gaps around a stacked board, roughly
private const val SIDE_PANEL_MIN = 220.0
private const val HINT_SIDEBAR_MIN = 260.0
private const val HINT_SIDEBAR_MAX = 380.0
private const val COLUMN_GAP = 20.0

internal fun chooseLayout(width: Double, height: Double, placement: HintPlacement): LayoutChoice {
    val stacked = minOf(width, height - STACK_CHROME, MAX_BOARD)
    val beside = minOf(height, width - SIDE_PANEL_MIN)
    val side = width > height && height < 560 && beside > stacked * 1.1
    // Even when asked for, a sidebar must leave a usable board
    val possible = !side && width - HINT_SIDEBAR_MIN - COLUMN_GAP >= 320
    return LayoutChoice(side, when (placement) {
        HintPlacement.SIDEBAR -> possible
        HintPlacement.BELOW -> false
        HintPlacement.AUTO -> possible && width - stacked >= HINT_SIDEBAR_MIN + 2 * COLUMN_GAP
    })
}

internal fun SudokuApp.currentLayout(): LayoutChoice =
    chooseLayout(window.innerWidth.toDouble(), window.innerHeight.toDouble(), hintPlacement)

private fun pixels(value: String): Double = value.removeSuffix("px").toDoubleOrNull() ?: 0.0

/**
 * Fit the board to the space that is really there: the window without safe areas and browser bars, less the header
 * and controls as they were just laid out (their height depends on language and text size). Runs before paint after
 * every render, and again when the window changes. If the parts do not fit, the page scrolls; nothing is cropped.
 */
internal fun SudokuApp.applyBoardSize() {
    val wrapper = document.querySelector(".game-wrapper") as? HTMLElement ?: return
    val game = wrapper.querySelector(".game") as? HTMLElement ?: return
    val header = game.querySelector(".game-header") as? HTMLElement ?: return
    val controls = game.querySelector(".play-panel") as? HTMLElement ?: return
    val layout = currentLayout()
    val visibleHints = showHints && !(isPaused && trackPlayTime)
    val sidebar = visibleHints && layout.hintSidebar
    val card = visibleHints && !layout.hintSidebar
    fun mark(name: String, on: Boolean) { if (on) game.classList.add(name) else game.classList.remove(name) }
    fun set(name: String, value: Double) = game.style.setProperty(name, "${value}px")

    mark("side", layout.side)
    mark("hint-sidebar-open", sidebar)
    mark("hint-card-open", card)  // Only then is there a fourth row, and a gap before it
    // Short of height: leave out the statistics line rather than shrink the board
    val extraRows = card || game.querySelector(".action-choice") != null
    mark("tight", extraRows && !layout.side && window.innerHeight < 700)

    val outer = window.getComputedStyle(wrapper)
    val inner = window.getComputedStyle(game)
    val padX = listOf(outer.paddingLeft, outer.paddingRight, inner.paddingLeft, inner.paddingRight).sumOf(::pixels)
    val padY = listOf(outer.paddingTop, outer.paddingBottom, inner.paddingTop, inner.paddingBottom).sumOf(::pixels)
    val gap = pixels(inner.getPropertyValue("row-gap"))
    val height = wrapper.clientHeight - padY
    fun width() = wrapper.clientWidth - padX  // Read again each time: a scrollbar takes some of it
    fun chrome() = header.getBoundingClientRect().height + controls.getBoundingClientRect().height

    set("--head-gap", 0.0)
    if (layout.side) {
        repeat(2) {
            val panelMin = if (card) 300.0 else SIDE_PANEL_MIN
            val board = minOf(height, width() - COLUMN_GAP - panelMin, MAX_BOARD).coerceAtLeast(minOf(220.0, width()))
            val panel = (width() - COLUMN_GAP - board).coerceAtMost(460.0)
            set("--board-size", board)
            set("--panel-size", panel)
            mark("square-pad", panel < 290)
            mark("small-board", board < 500)
        }
        set("--hint-height", (height - chrome() - 2 * gap).coerceAtLeast(130.0))
        return
    }

    val sidebarWidth = if (sidebar) (0.28 * width()).coerceIn(HINT_SIDEBAR_MIN, HINT_SIDEBAR_MAX) else 0.0
    val cardMin = if (card) (0.3 * height).coerceIn(150.0, 260.0) else 0.0
    fun widest() = minOf(width() - if (sidebar) sidebarWidth + COLUMN_GAP else 0.0, MAX_BOARD)
    fun others() = chrome() + 2 * gap + if (card) cardMin + gap else 0.0
    var board = widest()
    // The controls are as wide as the board, or wider where a small one would cramp them; their height depends on that
    for (pass in 1..4) {
        set("--board-size", board)
        set("--panel-size", maxOf(board, minOf(widest(), 440.0)))
        mark("square-pad", widest() < 260)
        mark("small-board", board < 500)
        // Whole pixels, so that a rounding error cannot make the page scroll
        val next = floor(height - others()).coerceAtLeast(240.0).coerceAtMost(widest())
        if (next in board - 0.5..board + 0.5) break
        board = next
    }
    val spare = (height - others() - board).coerceAtLeast(0.0)
    set("--hint-size", sidebarWidth)
    set("--hint-height", if (sidebar) board + gap + controls.getBoundingClientRect().height else cardMin + spare)
    // On a tall phone some of the room goes above the board; the controls stay right below it
    if (!visibleHints) set("--head-gap", (spare * 0.35).coerceAtMost(40.0))
}
