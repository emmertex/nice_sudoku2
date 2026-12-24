import domain.SavedGameState
import domain.resultId
import domain.review.*
import kotlinx.browser.localStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Store [value], and if there is no room for it, in place of recorded solves. Throws if that does not help either. */
internal fun store(key: String, value: String) = ReviewStore.makingRoom { localStorage.setItem(key, value) }

/**
 * The timelines of games, for looking back at them: those still going on, and the last finished ones.
 *
 * They are kept apart from games and results, one key for each attempt. Nothing else depends on them, so they are the
 * first thing to go when storage is short, and trouble with them raises no alarm. A timeline is written before its
 * game: if the page closes in between, [Recording.plus] finds the move that is missing from the game.
 */
internal object ReviewStore {
    const val RUNNING_PREFIX = "nice_sudoku_timeline_"
    const val PREFIX = "nice_sudoku_review_"
    const val RECORD_KEY = "nice_sudoku_record_solves"

    /** The most finished solves that are kept, and the most unfinished ones. */
    const val MOST = 10
    const val MOST_RUNNING = 20
    /** The most characters for all of them together, names included. A browser gives a site about five million. */
    const val MAX_SIZE = 300_000
    /** With fewer moves than this there is nothing to look back at. */
    const val MIN_STEPS = 3

    /** Finished solves, the last one first. [unreadable] counts those that are damaged or from a later version. */
    class Reviews(val list: List<Timeline>, val unreadable: Int)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    /** The last text written or read, so that a long game is not decoded with every move. */
    private var known: Pair<String, Recording>? = null

    private fun decode(text: String): Timeline? = try { json.decodeFromString<Timeline>(text) } catch (e: Throwable) { null }

    /** Trouble with a recording must never reach the game. */
    private inline fun quietly(action: () -> Unit) {
        try { action() } catch (e: Throwable) { console.log("Recorded solves: ${e.message}") }
    }

    // ----- The setting -----

    /** Read each time, so that a choice made in another tab counts here too. */
    fun enabled(): Boolean = try { localStorage.getItem(RECORD_KEY) != "false" } catch (e: Throwable) { false }

    /** Turning it off also drops what was recorded of unfinished games. Finished solves stay until they are deleted. */
    fun setEnabled(on: Boolean) = quietly {
        store(RECORD_KEY, "$on")
        if (!on) for (key in storedKeys(RUNNING_PREFIX)) localStorage.removeItem(key)
    }

    // ----- While a game goes on -----

    /** Note what led from [before] to [after]: two states of the same attempt that has no result yet. */
    fun record(before: SavedGameState, after: SavedGameState, kind: EventKind) = quietly {
        // Hint replies arrive outside saveCurrentState and can outlive their board.
        if (kind == EventKind.HINT_SHOWN) {
            val saved = GameStateManager.loadGame(before.puzzleId) ?: return
            if (saved.attempt != before.attempt || saved.currentState != before.currentState ||
                saved.hintCount != before.hintCount || saved.isCompleted || saved.counted) return
        }
        val from = Board.ofState(before.currentState) ?: return
        val to = Board.ofState(after.currentState) ?: return
        if ((from == to) == kind.changesBoard || !enabled()) return
        val id = resultId(before.puzzleId, before.attempt)
        val key = RUNNING_PREFIX + id
        val text = localStorage.getItem(key)
        if (text != null && isNewer(text)) return
        // Without a recording that leads to this board, a new one starts here and says so
        val recording = text?.let { recording(it, before, id) }?.plus(kind, from, to)
            ?: timelineFor(before, id)?.let(Recording::of)?.plus(kind, from, to) ?: return
        val next = json.encodeToString(recording.timeline.copy(savedAt = currentTimeMillis()))
        if (write(key, next)) known = next to recording
        else localStorage.removeItem(key)  // It would end before this move
    }

    private fun recording(text: String, game: SavedGameState, id: String): Recording? {
        val recording = known?.takeIf { it.first == text }?.second ?: decode(text)?.let(Recording::of)?.also { known = text to it } ?: return null
        return recording.takeIf { it.timeline.finish.isEmpty() && it.timeline.belongsTo(game, id) }
    }

    private fun isNewer(text: String): Boolean = try { (JSON.parse<dynamic>(text).version as? Number)?.toInt()?.let { it > Timeline.VERSION } == true } catch (e: Throwable) { false }

    /**
     * The attempt is over: keep its timeline as a review. If the result was [recordedBefore], a review that is already
     * there is the right one.
     */
    fun finish(game: SavedGameState, completedOn: String?, recordedBefore: Boolean) = quietly {
        val id = resultId(game.puzzleId, game.attempt)
        val running = localStorage.getItem(RUNNING_PREFIX + id)
        if (running != null && isNewer(running)) return
        val existing = localStorage.getItem(PREFIX + id)
        if (enabled() && (existing == null || (!recordedBefore && !isNewer(existing)))) {
            localStorage.removeItem(PREFIX + id)
            val timeline = running?.let { recording(it, game, id) }?.timeline?.copy(finish = game.currentState.take(81), completedOn = completedOn,
                savedAt = maxOf(currentTimeMillis(), (entries(PREFIX).maxOfOrNull { it.savedAt } ?: 0L) + 1),
                category = game.category, title = game.title.trim().take(Timeline.MAX_TITLE))
            if (timeline != null && reviewable(timeline) != null) write(PREFIX + id, json.encodeToString(timeline))
        }
        localStorage.removeItem(RUNNING_PREFIX + id)
    }

    /** Drop the recording of an unfinished game that was deleted or begun again. */
    fun forgetRunning(puzzleId: String) = quietly {
        for (key in storedKeys(RUNNING_PREFIX)) if (key.removePrefix(RUNNING_PREFIX).substringBeforeLast('#') == puzzleId) localStorage.removeItem(key)
    }

    // ----- Finished solves -----

    private fun reviewable(timeline: Timeline): Replay? = Replay.of(timeline, finished = true)?.takeIf { it.steps.size >= MIN_STEPS }

    fun load(): Reviews = try {
        val keys = storedKeys(PREFIX)
        val good = keys.mapNotNull { key -> localStorage.getItem(key)?.let(::decode)?.takeIf { PREFIX + it.id == key && reviewable(it) != null } }
        Reviews(good.sortedWith(compareByDescending<Timeline> { it.savedAt }.thenBy { it.id }), keys.size - good.size)
    } catch (e: Throwable) { Reviews(emptyList(), 0) }

    /** The solve with this [id], checked and ready to be walked through. Null if there is none that can be. */
    fun find(id: String): Replay? = try {
        localStorage.getItem(PREFIX + id)?.let(::decode)?.takeIf { it.id == id }?.let(::reviewable)
    } catch (e: Throwable) { null }

    /** Whether [id] is taken, also by one that cannot be read. */
    fun has(id: String): Boolean = localStorage.getItem(PREFIX + id) != null

    fun delete(id: String) = quietly { localStorage.removeItem(PREFIX + id) }

    /** Also removes those that cannot be read. */
    fun deleteAll() = quietly { for (key in storedKeys(PREFIX)) localStorage.removeItem(key) }

    // ----- Room -----

    private class Entry(val key: String, val savedAt: Long)

    /** Those that cannot be read count as the oldest. */
    private fun entries(prefix: String): List<Entry> = storedKeys(prefix).map { key -> Entry(key, localStorage.getItem(key)?.let(::decode)?.savedAt ?: 0L) }.sortedBy { it.savedAt }

    private fun size(): Int = (storedKeys(PREFIX) + storedKeys(RUNNING_PREFIX)).sumOf { it.length + (localStorage.getItem(it)?.length ?: 0) }

    /** Give up one timeline, but not [except]: the oldest finished one, or if there is none the oldest unfinished one. */
    private fun dropOldest(except: String? = null): Boolean {
        val key = (entries(PREFIX) + entries(RUNNING_PREFIX)).firstOrNull { it.key != except }?.key ?: return false
        localStorage.removeItem(key)
        return true
    }

    /** Write a timeline within the limits. False if it does not fit. */
    private fun write(key: String, text: String): Boolean {
        val (prefix, most) = if (key.startsWith(PREFIX)) PREFIX to MOST else RUNNING_PREFIX to MOST_RUNNING
        val others = storedKeys(prefix) - key
        if (others.size >= most) entries(prefix).filter { it.key != key }.take(others.size - most + 1).forEach { localStorage.removeItem(it.key) }
        val before = localStorage.getItem(key)?.let { key.length + it.length } ?: 0
        while (size() - before + key.length + text.length > MAX_SIZE) if (!dropOldest(except = key)) return false
        while (true) try {
            localStorage.setItem(key, text)
            return true
        } catch (e: Throwable) { if (!isFull(e) || !dropOldest(except = key)) return false }
    }

    /** Run [write], which stores something else. While storage is full, give up a timeline for it and try again. */
    fun makingRoom(write: () -> Unit) {
        while (true) try { return write() } catch (e: Throwable) {
            if (!isFull(e) || !try { dropOldest() } catch (blocked: Throwable) { false }) throw e
        }
    }

    private fun isFull(e: Throwable): Boolean = e.asDynamic().name as? String in setOf("QuotaExceededError", "NS_ERROR_DOM_QUOTA_REACHED")
}
