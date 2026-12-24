import domain.GameResult
import domain.improvement
import domain.resultId
import domain.resultOf
import kotlinx.browser.localStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal const val STORAGE_PREFIX = "nice_sudoku_"

/** Every stored key that starts with [prefix]. Throws if storage cannot be read at all. */
internal fun storedKeys(prefix: String): List<String> =
    (0 until localStorage.length).mapNotNull { localStorage.key(it) }.filter { it.startsWith(prefix) }

/**
 * The results behind the statistics, apart from the saved games.
 *
 * Each result has a key of its own, named after the attempt. Recording one therefore rewrites nothing else, two tabs
 * cannot overwrite each other, and the same completion reported twice is still one result. Nothing is written while
 * a game is being played.
 */
internal object PlayHistory {
    const val RESULT_PREFIX = "nice_sudoku_result_"
    const val STATE_KEY = "nice_sudoku_history_state"

    /**
     * @property generation how often statistics were cleared; results of earlier generations are ignored, so a clear
     *   that was cut short is still complete
     * @property baselineDone games finished before 1.6 have been taken over, or were cleared: never do it again
     */
    @Serializable
    internal data class State(val version: Int = 1, val generation: Int = 0, val baselineDone: Boolean = false)

    /** [complete] is false if some results could not be read, so that totals can say so instead of looking final. */
    class Results(val list: List<GameResult>, val complete: Boolean)

    enum class Recorded { STORED, ALREADY_THERE, FAILED }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    private inline fun <reified T> decode(text: String): T? = try { json.decodeFromString<T>(text) } catch (e: Throwable) { null }

    private fun write(key: String, value: String): Boolean = try {
        store(key, value)
        true
    } catch (e: Throwable) {
        GameStateManager.storageWarning = "Changes could not be saved. Storage may be full or unavailable. Export a recovery copy."
        false
    }

    /** Null if there is a state that cannot be read, which must not be mistaken for a first launch. */
    private fun state(): State? = try {
        val text = localStorage.getItem(STATE_KEY)
        if (text == null) State() else decode<State>(text)
    } catch (e: Throwable) { null }

    private fun loadAll(): Results = try {
        val keys = storedKeys(RESULT_PREFIX)
        val results = keys.mapNotNull { key ->
            // The decoder supplies defaults even for {}. Check identity before using a
            // record to choose the active generation or include it in the totals.
            val text = localStorage.getItem(key) ?: return@mapNotNull null
            decode<GameResult>(text)?.takeIf {
                it.id.isNotBlank() && RESULT_PREFIX + it.id == key && it.boardId.isNotBlank() &&
                    it.generation >= 0 && it.hintRequests >= 0 && it.mistakes >= 0 &&
                    (!it.comparable || (it.timeMs ?: 0L) > 0)
            }
        }
        Results(results, results.size == keys.size)
    } catch (e: Throwable) { Results(emptyList(), false) }

    private fun generationOf(all: Results): Int = maxOf(state()?.generation ?: 0, all.list.maxOfOrNull { it.generation } ?: 0)

    fun generation(): Int = generationOf(loadAll())

    fun load(): Results {
        val all = loadAll()
        val generation = generationOf(all)
        return Results(all.list.filter { it.generation == generation }, all.complete)
    }

    /** Store [result] unless its attempt already has one. */
    fun record(result: GameResult): Recorded {
        val key = RESULT_PREFIX + result.id
        val existing = try { localStorage.getItem(key) } catch (e: Throwable) { return Recorded.FAILED }
        // One that cannot be read is kept as it is. One left behind by an interrupted clear may be replaced.
        if (existing != null && (decode<GameResult>(existing)?.generation ?: Int.MAX_VALUE) >= result.generation) return Recorded.ALREADY_THERE
        return if (write(key, json.encodeToString(result))) Recorded.STORED else Recorded.FAILED
    }

    /** The number for a new attempt at [saveId]: one that has neither a result nor a review yet, even if the save was deleted. */
    fun nextAttempt(saveId: String): Int = try {
        generateSequence(0) { it + 1 }.first { resultId(saveId, it).let { id -> localStorage.getItem(RESULT_PREFIX + id) == null && !ReviewStore.has(id) } }
    } catch (e: Throwable) { 0 }

    /**
     * Take over the games that were finished before results were recorded, once. Each keeps its ID, so a run that was
     * interrupted can be repeated. Only when all of them are stored is the job marked as done.
     */
    fun importFinishedGames() {
        val state = state() ?: return
        if (state.baselineDone) return
        val games = GameStateManager.loadAllGames()
        if (!GameStateManager.savesReadable()) return
        val generation = generation()
        val outcomes = games.values.filter { it.isCompleted && !it.counted }.map { record(resultOf(it, null, null, generation)) }
        if (Recorded.FAILED !in outcomes) write(STATE_KEY, json.encodeToString(state.copy(baselineDone = true)))
    }

    /** Store results that did not fit when their game was finished. */
    fun retryUnstored() {
        val waiting = GameStateManager.gamesWithUnstoredResult()
        if (waiting.isEmpty()) return
        val generation = generation()
        for (game in waiting) {
            val result = game.unstoredResult ?: continue
            if (result.generation < generation || record(result) != Recorded.FAILED) GameStateManager.saveGame(game.copy(unstoredResult = null))
        }
    }

    /**
     * Forget all results, and leave games, preferences and bookmarks alone. The new generation is written first: once
     * that is stored nothing counts any more, even if removing the old results is interrupted.
     */
    fun clear(): Boolean {
        val next = generation() + 1
        if (!write(STATE_KEY, json.encodeToString(State(generation = next, baselineDone = true)))) return false
        try {
            // A second tab can finish a game after the reset but before cleanup.
            for (key in storedKeys(RESULT_PREFIX)) {
                val text = localStorage.getItem(key) ?: continue
                if ((decode<GameResult>(text)?.generation ?: -1) < next) localStorage.removeItem(key)
            }
        } catch (e: Throwable) { console.log("Old results are still stored: ${e.message}") }
        return true
    }

    /** By how much [result] beat the best comparable time so far, if it did. */
    fun improvementOf(result: GameResult): Long? = improvement(result, load().list)
}

/** Bookmarked puzzles, one key each so that tabs cannot undo each other's changes. They are independent of saved games. */
internal object Bookmarks {
    private const val PREFIX = "nice_sudoku_bookmark_"

    fun contains(id: String): Boolean = try { localStorage.getItem(PREFIX + id) != null } catch (e: Throwable) { false }

    fun all(): Set<String> = try { storedKeys(PREFIX).map { it.removePrefix(PREFIX) }.toSet() } catch (e: Throwable) { emptySet() }

    fun set(id: String, on: Boolean) {
        try {
            if (on) store(PREFIX + id, "1") else localStorage.removeItem(PREFIX + id)
        } catch (e: Throwable) {
            GameStateManager.storageWarning = "Changes could not be saved. Storage may be full or unavailable. Export a recovery copy."
        }
    }
}
