package adapter

import kotlin.test.*
import kotlinx.browser.window
import kotlinx.coroutines.*
import kotlin.js.Promise

class GameEngineTest {
    @Test fun undoRestoresAutomaticCandidatesAndExactNotes() {
        val engine = GameEngine()
        engine.loadPuzzle("0".repeat(81))
        engine.setUserEliminations(0, setOf(2, 4))
        val before = engine.getCurrentGrid()
        engine.recordAction(engine.createPlacementAction(0, 1, before.getCell(0).displayCandidates))
        engine.setCellValue(0, 1)
        assertTrue(engine.undoLastAction())
        assertEquals(before, engine.getCurrentGrid())
    }

    @Test fun undoPlacementRestoresBlankManualNotes() {
        val engine = GameEngine()
        engine.loadPuzzle("0".repeat(81))
        engine.setUserEliminations(0, (1..9).toSet())
        engine.recordAction(engine.createPlacementAction(0, 3, emptySet()))
        engine.setCellValue(0, 3)
        engine.undoLastAction()
        assertTrue(engine.getCurrentGrid().getCell(0).displayCandidates.isEmpty())
        assertEquals((1..9).toSet(), engine.getCurrentGrid().getCell(1).candidates)
    }

    @Test fun localLoadAndRestorationNeverFetch() {
        val original = window.asDynamic().fetch
        var calls = 0
        window.asDynamic().fetch = { _: dynamic, _: dynamic -> calls++; Promise.reject(Throwable("unexpected")) }
        try {
            val engine = GameEngine()
            engine.loadPuzzle("0".repeat(81))
            engine.setCellValue(0, 1)
            engine.setCellValue(10, 2)
            assertEquals(0, calls)
        } finally { window.asDynamic().fetch = original }
    }

    @Test fun staleSolveCannotOverwriteAnotherPuzzle(): Promise<Unit> = MainScope().promise {
        val original = window.asDynamic().fetch
        var resolve: ((dynamic) -> Unit)? = null
        window.asDynamic().fetch = { _: dynamic, _: dynamic -> Promise<dynamic> { done, _ -> resolve = done } }
        try {
            val engine = GameEngine()
            engine.loadPuzzle("0".repeat(81))
            engine.solve()
            yield()
            engine.loadPuzzle("1" + "0".repeat(80))
            val response = js("({ok:true, status:200})")
            response.text = { Promise.resolve("{\"success\":true,\"hasSolution\":false}") }
            resolve!!(response)
            delay(30)
            assertEquals(1, engine.getCurrentGrid().getCell(0).value)
            assertEquals(1, engine.getCurrentGrid().cells.count { it.isSolved })
        } finally { window.asDynamic().fetch = original }
    }

    private val found = """{"success":true,"techniques":{"Naked Singles":[{"id":"a","techniqueName":"Naked Singles","description":"","solvedCells":[{"cell":0,"digit":1}]}]}}"""
    private val nothing = """{"success":true,"techniques":{}}"""

    private fun response(status: Int, body: String): dynamic {
        val response = js("({})")
        response.ok = status in 200..299
        response.status = status
        response.text = { Promise.resolve(body) }
        return response
    }

    /** Runs a search whose requests are answered by [fetch], and calls [check] once it has ended. */
    private fun searching(fetch: (dynamic) -> Promise<dynamic>, meanwhile: suspend (GameEngine) -> Unit = {}, check: (GameEngine, Int) -> Unit): Promise<Unit> = MainScope().promise {
        val original = window.asDynamic().fetch
        window.asDynamic().fetch = { _: dynamic, init: dynamic -> fetch(init) }
        try {
            val engine = GameEngine()
            engine.requestTimeoutMs = 60
            engine.loadPuzzle("0".repeat(81))
            var ready = 0
            engine.onHintsReady = { ready++ }
            engine.findAllTechniques()
            assertEquals(HintStatus.LOADING, engine.hintStatus)
            yield()
            meanwhile(engine)
            delay(150)
            check(engine, ready)
        } finally { window.asDynamic().fetch = original }
    }

    private fun ending(status: HintStatus, fetch: (dynamic) -> Promise<dynamic>) = searching(fetch) { engine, ready ->
        assertEquals(status, engine.hintStatus)
        assertEquals(1, ready)
        assertEquals(status !in setOf(HintStatus.READY, HintStatus.NONE), status.undelivered)
    }

    @Test fun aSearchWithHintsIsReady() = ending(HintStatus.READY) { Promise.resolve(response(200, found)) }
    @Test fun aSearchWithoutHintsSaysSo() = ending(HintStatus.NONE) { Promise.resolve(response(200, nothing)) }
    @Test fun aLostConnectionIsOffline() = ending(HintStatus.OFFLINE) { Promise.reject(js("new TypeError('Failed to fetch')").unsafeCast<Throwable>()) }
    @Test fun aMissingSolverIsOffline() = ending(HintStatus.OFFLINE) { Promise.resolve(response(502, "")) }
    @Test fun tooManyRequestsAreNamed() = ending(HintStatus.RATE_LIMITED) { Promise.resolve(response(429, "")) }
    @Test fun aBusySolverIsNamed() = ending(HintStatus.BUSY) { Promise.resolve(response(503, "")) }
    @Test fun aServerErrorIsAFailure() = ending(HintStatus.FAILED) { Promise.resolve(response(500, "")) }
    @Test fun aFailedSearchIsNotAnEmptyOne() = ending(HintStatus.FAILED) { Promise.resolve(response(200, """{"success":false,"techniques":{},"error":"x"}""")) }
    @Test fun anAnswerThatDoesNotComeIsATimeout() = ending(HintStatus.TIMEOUT) { init ->
        Promise { _, reject -> init.signal.addEventListener("abort", { reject(js("new DOMException('', 'AbortError')").unsafeCast<Throwable>()) }) }
    }

    @Test fun aMoveDuringTheSearchDiscardsTheAnswer(): Promise<Unit> {
        var resolve: ((dynamic) -> Unit)? = null
        return searching({ Promise { done, _ -> resolve = done } }, meanwhile = {
            it.setCellValue(5, 5)
            resolve!!(response(200, found))
        }) { engine, ready ->
            assertEquals(HintStatus.INTERRUPTED, engine.hintStatus)
            assertEquals(0, ready)
            assertTrue(engine.getHints().isEmpty())
        }
    }

    @Test fun anInterruptedSearchStaysSilentButHintsOnShowAreKept(): Promise<Unit> {
        var resolve: ((dynamic) -> Unit)? = null
        return searching({ Promise { done, _ -> resolve = done } }, meanwhile = {
            assertTrue(it.interruptHintRequest())
            resolve!!(response(200, found))
        }) { engine, ready ->
            assertEquals(HintStatus.INTERRUPTED, engine.hintStatus)
            assertEquals(0, ready)
        }.then { }.unsafeCast<Promise<Unit>>().then {
            searching({ Promise.resolve(response(200, found)) }) { engine, _ ->
                assertFalse(engine.interruptHintRequest())
                assertEquals(1, engine.getHints().size)
                engine.toggleCandidate(40, 3)
                assertEquals(HintStatus.STALE, engine.hintStatus)
                assertFalse(engine.hintStatus.undelivered)
                assertTrue(engine.getHints().isEmpty())
            }
        }.unsafeCast<Promise<Unit>>()
    }

    @Test fun severalChangesAreOneStep() {
        val engine = GameEngine()
        engine.loadPuzzle("0".repeat(81))
        engine.setUserEliminations(1, setOf(7))
        val before = engine.getCurrentGrid()
        // R1C2 has lost its 7 already, so undo must not bring that back
        assertTrue(engine.applyAsOneStep(emptyList(), listOf(0 to 7, 1 to 7, 0 to 3, 80 to 7)))
        assertEquals(listOf("R1C1<>3,7&R9C9<>7"), engine.getActionStack())
        assertEquals(setOf(3, 7), engine.getCurrentGrid().getCell(0).userEliminations)
        assertTrue(engine.undoLastAction())
        assertEquals(before, engine.getCurrentGrid())
        assertFalse(engine.canUndo())
        assertFalse(engine.applyAsOneStep(emptyList(), listOf(1 to 7)), "nothing to change")
        assertFalse(engine.canUndo())
        // A single change is written as before 1.7, so that version can undo it too
        assertTrue(engine.applyAsOneStep(listOf(1 to 4), emptyList()))
        assertEquals(listOf("R1C2=4;e:7"), engine.getActionStack())
        engine.undoLastAction()
        assertEquals(before, engine.getCurrentGrid())
        assertTrue(engine.applyAsOneStep(listOf(1 to 4, 9 to 5), emptyList()))
        engine.undoLastAction()
        assertEquals(before, engine.getCurrentGrid())
    }
}
