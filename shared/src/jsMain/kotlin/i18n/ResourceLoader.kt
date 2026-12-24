package i18n

import kotlinx.browser.window
import kotlin.js.Promise
import org.w3c.xhr.XMLHttpRequest

private val preloaded = mutableMapOf<String, String>()

/**
 * Fetch the files of these languages, so that [LanguageManager] finds them in memory. The promise is always
 * fulfilled: a file that could not be fetched is requested again when it is needed.
 *
 * This is what makes texts available offline. The service worker answers `fetch`, but browsers do not pass it the
 * synchronous requests below.
 */
fun preloadLanguages(codes: Collection<String>): Promise<Unit> {
    val requests = codes.map { "/languages/$it.json" }.filter { it !in preloaded }.map { path ->
        window.fetch(path)
            .then { response -> if (response.ok) response.text() else Promise.reject(Exception("HTTP ${response.status}")) }
            .then { text -> preloaded[path] = text }
            .catch { println("Could not preload $path: ${it.message}") }
    }
    return Promise.all(requests.toTypedArray()).then { }
}

/** Preloaded files if possible, otherwise a synchronous request, which needs a connection. */
internal actual object ResourceLoader {
    actual fun loadResource(path: String): String? {
        preloaded[path]?.let { return it }
        return try {
            val xhr = XMLHttpRequest()
            xhr.open("GET", path, false) // Synchronous - OK for bundled resources
            xhr.send()
            if (xhr.status == 200.toShort() || xhr.status == 0.toShort()) {
                xhr.responseText
            } else {
                null
            }
        } catch (e: Throwable) {
            null
        }
    }
}

