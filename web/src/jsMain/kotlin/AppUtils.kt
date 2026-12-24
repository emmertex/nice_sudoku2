import kotlinx.browser.window

/**
 * Utility extension functions for SudokuApp.
 */

internal fun SudokuApp.formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    
    return if (hours > 0) {
        "${hours}h ${minutes}m ${seconds}s"
    } else if (minutes > 0) {
        "${minutes}m ${seconds}s"
    } else {
        "${seconds}s"
    }
}

private fun toastRegion() = persistentElement("toast") {
    setAttribute("role", "status")
}

/** Show a passing message. It lives outside the screen, so neither needs the other to be redrawn. */
internal fun SudokuApp.showToast(message: String) {
    clearToast()
    toastMessage = message
    toastRegion().apply {
        className = "toast"
        textContent = message
    }
    toastTimeoutId = window.setTimeout({ clearToast() }, 2500)
}

/** Drop the toast and its timer, so an old timer cannot cut a newer toast short. */
internal fun SudokuApp.clearToast() {
    toastTimeoutId?.let { window.clearTimeout(it) }
    toastTimeoutId = null
    toastMessage = null
    toastRegion().apply {
        className = ""
        textContent = ""
    }
}

internal const val APP_VERSION = "v1.8.0"

internal fun SudokuApp.loadChangelog() {
    val onboarding = firstRun
    changelogLoading = true
    changelogError = null
    currentVersion = APP_VERSION
    val promise = window.fetch("/CHANGELOG.md?v=$APP_VERSION")
    promise.then { response ->
        if (!response.ok) throw IllegalStateException("Release notes unavailable (${response.status})")
        response.text()
    }.then { text ->
        if (!text.startsWith("# $APP_VERSION - ")) throw IllegalStateException("Release notes do not match this version")
        changelogContent = text
        changelogLoading = false
        when {
            GameStateManager.getLastSeenVersion() == APP_VERSION -> {}
            // Nothing is new to someone who has never played
            onboarding -> GameStateManager.setLastSeenVersion(APP_VERSION)
            else -> showVersionModal = true
        }
        if (showVersionModal) render()
    }.catch {
        changelogLoading = false
        changelogError = "Could not load release notes. Please try again."
        if (showVersionModal) render()
    }
}
