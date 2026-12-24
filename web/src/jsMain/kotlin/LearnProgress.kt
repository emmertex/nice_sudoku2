import domain.CivilDate
import domain.learn.Exercise
import domain.learn.ExerciseHistory
import kotlinx.browser.localStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * What the player has looked at and solved in Learn, apart from games and statistics.
 *
 * Each example and exercise has a key of its own, named after its stable ID. A change reads what is stored first and
 * only ever adds to it, so two tabs cannot take anything from each other.
 */
internal object LearnProgress {
    const val PREFIX = "nice_sudoku_learn_"
    const val STATE_KEY = "nice_sudoku_learn_state"
    private const val UNREADABLE_STATE_KEY = "nice_sudoku_unreadable_learn_state"

    /** [generation] is how often the progress was reset. Records of an earlier generation do not count. */
    @Serializable
    internal data class State(val version: Int = 1, val generation: Int = 0)

    /**
     * @property viewed the example was followed to its last step
     * @property alone solved at the first answer, without help, on a day it was not tried before
     * @property helped solved in any other way
     * @property triedOn the last day it was tried or explained, as an epoch day
     */
    @Serializable
    internal data class Record(
        val id: String, val generation: Int = 0, val viewed: Boolean = false,
        val alone: Boolean = false, val helped: Boolean = false, val triedOn: Int? = null
    )

    /** [complete] is false if some records could not be read, so that counts can say so. */
    class Records(val byId: Map<String, Record>, val complete: Boolean) {
        fun of(exercise: Exercise): Record = byId[exercise.id] ?: Record(exercise.id)
        fun history(exercise: Exercise): ExerciseHistory = of(exercise).let { ExerciseHistory(it.alone, it.triedOn) }
        /** Techniques whose example was viewed or that have a solved exercise. */
        fun known(technique: String): Boolean = byId.values.any { it.id.substringBefore('/') == technique && (it.viewed || it.alone || it.helped) }
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private inline fun <reified T> decode(text: String): T? = try { json.decodeFromString<T>(text) } catch (e: Throwable) { null }

    internal fun warn() {
        GameStateManager.storageWarning = "Changes could not be saved. Storage may be full or unavailable. Export a recovery copy."
    }

    private fun write(key: String, value: String): Boolean = try {
        localStorage.setItem(key, value)
        true
    } catch (e: Throwable) {
        warn()
        false
    }

    private fun recordKeys() = storedKeys(PREFIX).filter { it != STATE_KEY }

    private fun read(key: String): Record? = localStorage.getItem(key)?.let { decode<Record>(it) }?.takeIf { PREFIX + it.id == key && it.generation >= 0 }

    /** Null if there is a state that cannot be read. */
    private fun state(): State? = localStorage.getItem(STATE_KEY).let { if (it == null) State() else decode<State>(it) }

    /** How often the progress was reset. What was begun in an earlier generation must not be stored any more. */
    fun generation(): Int = try { generation(recordKeys().mapNotNull(::read)) } catch (e: Throwable) { 0 }

    private fun generation(records: Collection<Record>): Int = maxOf(state()?.generation ?: 0, records.maxOfOrNull { it.generation } ?: 0)

    fun load(): Records = try {
        val keys = recordKeys()
        val all = keys.mapNotNull(::read)
        val generation = generation(all)
        Records(all.filter { it.generation == generation }.associateBy { it.id }, all.size == keys.size && state() != null)
    } catch (e: Throwable) { Records(emptyMap(), false) }

    /** Add to the record of [id]. One that cannot be read is kept as it is, and nothing is stored in its place. */
    fun update(id: String, change: (Record) -> Record) {
        try {
            val key = PREFIX + id
            val stored = localStorage.getItem(key)
            val record = read(key)
            if (stored != null && record == null) return
            val generation = generation(recordKeys().mapNotNull(::read))
            val before = record?.takeIf { it.generation == generation } ?: Record(id, generation)
            val after = change(before)
            if (after != record) write(key, json.encodeToString(after))
        } catch (e: Throwable) { warn() }
    }

    /**
     * Forget all learning progress. The new generation is stored first, so that a reset that was interrupted is still
     * complete. Records that cannot be read stay for the recovery export.
     */
    fun reset(): Boolean = try {
        val next = generation(recordKeys().mapNotNull(::read)) + 1
        // A state that cannot be read would block every reset. Set it aside, where the recovery export includes it
        if (state() == null) localStorage.setItem(UNREADABLE_STATE_KEY, localStorage.getItem(STATE_KEY)!!)
        write(STATE_KEY, json.encodeToString(State(generation = next))).also { stored ->
            if (stored) {
                for (key in recordKeys()) read(key)?.let { if (it.generation < next) localStorage.removeItem(key) }
                PracticeLog.removeBefore(next)
            }
        }
    } catch (e: Throwable) {
        warn()
        false
    }

    /**
     * Whether solving [exercise] today would show something: it was not tried or explained today. Tomorrow's date means
     * today as well, before a journey across the date line.
     */
    fun isFresh(exercise: Exercise, today: CivilDate): Boolean = load().of(exercise).triedOn.let { it == null || it - today.epochDay !in 0..1 }
}
