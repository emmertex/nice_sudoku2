import domain.CivilDate
import domain.learn.*
import kotlinx.browser.localStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * When exercises are due again, and the practice session in progress.
 *
 * These have keys of their own instead of fields in [LearnProgress]: version 1.7 rewrites its records without fields it
 * does not know, and would count other keys under its prefix as damaged. Both belong to a generation of the learning
 * progress, so a reset ends them, also one made in 1.7.
 */
internal object PracticeLog {
    const val PREFIX = "nice_sudoku_practice_"
    const val SESSION_KEY = "nice_sudoku_practice_session"
    private const val UNREADABLE_SESSION_KEY = "nice_sudoku_unreadable_practice_session"

    /** There is one for each exercise that was tried, however often. */
    @Serializable
    internal data class Entry(val id: String, val generation: Int, val review: ReviewState)

    /** [complete] is false if some entries could not be read. */
    class Reviews(private val records: LearnProgress.Records, private val byId: Map<String, Entry>, val complete: Boolean) {
        fun of(id: String): ReviewState? = records.byId[id].let { knownReview(byId[id]?.review, it?.triedOn, it?.alone == true) }
        fun of(exercise: Exercise): ReviewState? = of(exercise.id)
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private inline fun <reified T> decode(text: String): T? = try { json.decodeFromString<T>(text) } catch (e: Throwable) { null }

    private fun write(key: String, value: String): Boolean = try {
        localStorage.setItem(key, value)
        true
    } catch (e: Throwable) {
        LearnProgress.warn()
        false
    }

    private fun entryKeys() = storedKeys(PREFIX).filter { it != SESSION_KEY }
    private fun read(key: String): Entry? = localStorage.getItem(key)?.let { decode<Entry>(it) }?.takeIf { PREFIX + it.id == key && it.review.stage >= 0 }

    fun load(records: LearnProgress.Records = LearnProgress.load()): Reviews = try {
        val keys = entryKeys()
        val all = keys.mapNotNull(::read)
        val generation = LearnProgress.generation()
        Reviews(records, all.filter { it.generation == generation }.associateBy { it.id }, all.size == keys.size)
    } catch (e: Throwable) { Reviews(records, emptyMap(), false) }

    /** Store what an attempt changed. An entry that cannot be read is kept as it is, and nothing is stored in its place. */
    fun record(id: String, review: ReviewState, generation: Int) {
        try {
            val key = PREFIX + id
            if (localStorage.getItem(key) != null && read(key) == null) return
            write(key, json.encodeToString(Entry(id, generation, review)))
        } catch (e: Throwable) { LearnProgress.warn() }
    }

    // ----- The session in progress -----

    private fun sessionText(): String? = try { localStorage.getItem(SESSION_KEY) } catch (e: Throwable) { null }

    /** The stored session, or null if there is none that belongs to the current progress. */
    fun session(): PracticeRound? = sessionText()?.let { decode<PracticeRound>(it) }?.takeIf { it.generation == LearnProgress.generation() && it.items.isNotEmpty() }

    fun sessionUnreadable(): Boolean = sessionText()?.let { decode<PracticeRound>(it) == null } ?: false

    /** Store [round], in place of any other. One that cannot be read is set aside first, for the recovery export. */
    fun save(round: PracticeRound): Boolean = setAsideUnreadable() && write(SESSION_KEY, json.encodeToString(round))

    /** Forget the session [id], or an outdated one. A session started meanwhile in another tab stays. */
    fun discard(id: String?) {
        try {
            if (sessionUnreadable()) { if (setAsideUnreadable()) localStorage.removeItem(SESSION_KEY) }
            else if (session().let { it == null || it.id == id }) localStorage.removeItem(SESSION_KEY)
        } catch (e: Throwable) { LearnProgress.warn() }
    }

    private fun setAsideUnreadable(): Boolean {
        if (!sessionUnreadable()) return true
        val text = sessionText() ?: return true
        val place = generateSequence(1) { it + 1 }.map { if (it == 1) UNREADABLE_SESSION_KEY else "$UNREADABLE_SESSION_KEY.$it" }
            .first { key -> localStorage.getItem(key).let { it == null || it == text } }
        return write(place, text)
    }

    /** Remove what belongs to an earlier generation than [generation]. It no longer counts anyway. */
    fun removeBefore(generation: Int) {
        for (key in entryKeys()) read(key)?.let { if (it.generation < generation) localStorage.removeItem(key) }
        sessionText()?.let { decode<PracticeRound>(it) }?.let { if (it.generation < generation) localStorage.removeItem(SESSION_KEY) }
    }
}

/** What the player has done in one technique. "Alone" and "tried" count positions, not attempts. */
internal class PracticeFigures(val technique: String, val total: Int, val tried: Int, val alone: Int, val due: Int, val lastOn: CivilDate?)

internal fun practiceFigures(records: LearnProgress.Records, reviews: PracticeLog.Reviews, today: CivilDate): List<PracticeFigures> =
    TechniqueCatalog.courses.map { course ->
        val exercises = LearnLibrary.practice(course.id)
        val known = exercises.map(records::of).filter { it.triedOn != null || it.alone || it.helped }
        val states = exercises.mapNotNull(reviews::of)
        PracticeFigures(course.id, exercises.size, known.size, known.count { it.alone }, states.count { it.isDue(today) },
            known.mapNotNull { it.triedOn }.maxOrNull()?.let { CivilDate.fromEpochDay(it) })
    }.filter { it.tried > 0 }
