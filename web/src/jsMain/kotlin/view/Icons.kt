package view

import kotlinx.html.FlowOrPhrasingContent
import kotlinx.html.span
import kotlinx.html.unsafe

/**
 * Control icons, drawn for this app as inline SVG so they need no font, no network and follow the text colour.
 * All use a 24-unit box and a 2-unit stroke. They are decorative: the button around them carries the name.
 */
internal enum class Icon(internal val shapes: String) {
    MENU("<path d='M4 7h16M4 12h16M4 17h16'/>"),
    HELP("<path d='M8.6 9a3.5 3.5 0 1 1 5 3.2c-1.1.6-1.6 1.2-1.6 2.5'/><path d='M12 18.5v.1'/>"),
    PAUSE("<path d='M9 6v12M15 6v12'/>"),
    PLAY("<path d='M8 5.5v13l10.5-6.5z' fill='currentColor'/>"),
    /** A digit filling a cell. */
    PLACE("<rect x='3.5' y='3.5' width='17' height='17' rx='3'/><path d='M10 9l2.5-1.5v9M10 16.5h5'/>"),
    /** One pencil. */
    NOTES("<path d='M5 19l1-4.5L16 4.5l3.5 3.5-10 10zM13.5 7l3.5 3.5'/>"),
    /** Several small marks ticked off in one cell. */
    MULTI("<rect x='3.5' y='3.5' width='17' height='17' rx='3'/><path d='M8 8h.1M12 8h.1M16 8h.1M8 12h.1M8 16h.1' stroke-width='2.8'/><path d='M11.5 14.5l2 2 4-4.5'/>"),
    UNDO("<path d='M8.5 5L4.5 9l4 4'/><path d='M5 9h9a5 5 0 0 1 0 10h-4'/>"),
    ERASE("<path d='M9 18.5L3.5 13 12 4.5l7.5 7.5-6.5 6.5zM7.7 8.8l7.5 7.5M9 18.5h11'/>"),
    HINT("<path d='M9.5 16.5c0-2-3-3.2-3-6.8a5.5 5.5 0 0 1 11 0c0 3.6-3 4.8-3 6.8zM10 20h4'/>"),
    LOCK("<rect x='6' y='11' width='12' height='9' rx='2'/><path d='M8.5 11V8a3.5 3.5 0 0 1 7 0v3'/>"),
    CLOSE("<path d='M6.5 6.5l11 11M17.5 6.5l-11 11'/>"),
    PREVIOUS("<path d='M14.5 6l-6 6 6 6'/>"),
    NEXT("<path d='M9.5 6l6 6-6 6'/>"),
    FIRST("<path d='M17.5 6l-6 6 6 6M7 6v12'/>"),
    LAST("<path d='M6.5 6l6 6-6 6M17 6v12'/>"),
    CHECK("<path d='M5 12.5l4.5 4.5L19 7.5'/>"),
    STAR("<path d='M12 4l2.4 5.2 5.6.7-4.1 3.9 1.1 5.7-5-2.8-5 2.8 1.1-5.7L4 9.9l5.6-.7z'/>"),
    MISTAKE("<circle cx='12' cy='12' r='8.5'/><path d='M9 9l6 6M15 9l-6 6'/>"),
    BOOKMARK("<path d='M7 4.5h10v15l-5-4-5 4z'/>"),
    BOOKMARKED("<path d='M7 4.5h10v15l-5-4-5 4z' fill='currentColor'/>"),
    /** Begun but not finished. */
    HALF("<circle cx='12' cy='12' r='7'/><path d='M12 5a7 7 0 0 1 0 14z' fill='currentColor'/>"),
    RING("<circle cx='12' cy='12' r='3.5'/>"),
    /** An open book. */
    LEARN("<path d='M12 6.5C10 5 7.5 4.5 4 4.5v13c3.5 0 6 .5 8 2 2-1.5 4.5-2 8-2v-13c-3.5 0-6 .5-8 2zM12 6.5v13'/>"),
    CLOCK("<circle cx='12' cy='12' r='8.5'/><path d='M12 7.5V12l3 2'/>")
}

internal fun FlowOrPhrasingContent.icon(icon: Icon) {
    span("icon") {
        attributes["aria-hidden"] = "true"
        unsafe { +"<svg viewBox='0 0 24 24' focusable='false'>${icon.shapes}</svg>" }
    }
}
