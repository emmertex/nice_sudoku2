import domain.learn.Exercise
import domain.learn.ExerciseFile
import i18n.LanguageConfig
import kotlinx.browser.window
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.js.Promise

/**
 * The lessons and exercises. They are fetched when Learn is first opened, not with the game, and are part of the
 * offline cache. Nothing here needs the backend.
 */
internal object LearnLibrary {
    var exercises: List<Exercise> = emptyList()
        internal set
    /** Lesson texts by language. */
    internal val texts = mutableMapOf<String, JsonObject>()
    private var request: Promise<Unit>? = null
    var failed = false
        private set

    private val json = Json { ignoreUnknownKeys = true }
    private val language get() = LanguageConfig.currentLanguage

    val ready: Boolean get() = exercises.isNotEmpty() && language in texts

    /** Fetch what is missing for the current language, then call [done]. One failed attempt is reported, not repeated. */
    fun load(done: () -> Unit) {
        if (ready || request != null) return
        failed = false
        val wanted = language
        fun fetched(path: String) = window.fetch(path).then { if (it.ok) it.text() else Promise.reject(Exception("HTTP ${it.status}")) }
        val board = if (exercises.isNotEmpty()) Promise.resolve(Unit)
            else fetched("/learn/exercises.json").then { exercises = json.decodeFromString<ExerciseFile>(it).exercises }
        val text = if (wanted in texts) Promise.resolve(Unit)
            else fetched("/learn/$wanted.json").then { texts[wanted] = json.parseToJsonElement(it) as JsonObject }
        request = Promise.all(arrayOf(board, text)).then { }.catch {
            println("Lessons not loaded: ${it.message}")
            failed = true
        }.then {
            request = null
            // The language may have been changed meanwhile
            if (!failed && !ready) load(done) else done()
        }
    }

    /** A lesson text such as "lessons.x-wing.why". */
    fun text(key: String): String {
        var node: JsonObject? = texts[language]
        val path = key.split('.')
        for (part in path.dropLast(1)) node = node?.get(part) as? JsonObject
        return node?.get(path.last())?.jsonPrimitive?.contentOrNull ?: "[$key]"
    }

    fun example(technique: String): Exercise? = exercises.find { it.technique == technique && it.isExample }
    fun practice(technique: String): List<Exercise> = exercises.filter { it.technique == technique && !it.isExample }
}
