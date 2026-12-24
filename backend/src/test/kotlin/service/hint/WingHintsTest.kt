package service.hint

import dto.EliminationDto
import dto.ExplanationStepDto
import dto.TechniqueMatchDto
import i18n.HintStringInterpolation
import i18n.LanguageConfig
import org.junit.jupiter.api.TestInstance
import service.hint.converters.techniqueMatchToDto
import service.hint.helpers.formatCellName
import service.hint.techniques.WingMetadata
import service.hint.techniques.WingProof
import service.hint.techniques.detectWingType
import service.hint.techniques.extractWingMetadata
import service.hint.techniques.generateWingSteps
import sudoku.DataStorage.BasicGrid
import sudoku.DataStorage.SBRCGrid
import sudoku.Solvingtech.AlternatingInferenceChain2
import sudoku.Solvingtech.BruteForceSolver
import sudoku.Solvingtech.FindAll
import sudoku.displayFormating.SimpleAIC
import sudoku.match.AICMatch
import sudoku.match.SubsetMatch
import sudoku.match.TechniqueMatch
import sudoku.read.SudokuGridParser
import java.util.BitSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Checks wing hints against real solver matches: every cell, candidate and visibility claim is
 * compared with the board the solver was given.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WingHintsTest {
    private val locales = listOf("ar", "bn", "de", "en", "es", "fr", "hi", "pt", "ru", "ur", "zh")
    private val patternWing = Regex("([R-W]*XYZ|XY|W)_WING")

    private val boards = listOf(
        "..2..9.7..6.37.859..7.......7.9..38693.6472152.6..3.477.....16..49..672.6..7..5..",
        "2.36.5.819..214..6...78...2..645729..27.6.1...94821..7.591........57...97.2..6815",
        ".....9...319.7.524.8.25..9.821..5.6.7...6...2.3..9.4.1.5..87.3.16..2...5.7.5....."
    )

    private class RealWing(
        val name: String,
        val dto: TechniqueMatchDto,
        val match: TechniqueMatch,
        val grid: BasicGrid,
        val board: String,
        val solution: IntArray,
        /** True when [board] describes every pencil mark, false after extra marks were removed. */
        val exactBoard: Boolean
    ) {
        val type = detectWingType(dto.techniqueName)
        val metadata: WingMetadata? = extractWingMetadata(type, match, dto.eliminations, board)
        val label = "$name $match"

        fun candidates(cell: Int): Set<Int> = (1..9).filter { grid.hasCandidate(cell, it - 1) }.toSet()
    }

    private fun wingsOn(grid: BasicGrid, board: String, exactBoard: Boolean): List<RealWing> {
        val solution = IntArray(81)
        BruteForceSolver.solve(SudokuGridParser.readPuzzleString(board), solution, 1)
        // Wings are short chains. The default depth also searches long ones and needs more memory
        // than a test worker has.
        val chains = AlternatingInferenceChain2.TECHNIQUE
        val depth = chains.maxBreadth
        chains.setMaxbreadth(4)
        val found = try { FindAll.invoke(SBRCGrid(grid)) } finally { chains.setMaxbreadth(depth) }
        return found.mapKeys { (it.key as Enum<*>) to it.key }
            .filterKeys { (id, _) -> id.name.endsWith("WING") && !id.name.endsWith("X_WING") }
            .flatMap { (key, matches) ->
                val (id, technique) = key
                matches.distinctBy { it.toString() }.map {
                    RealWing(id.name, techniqueMatchToDto("test", technique, it, board), it, grid, board, solution, exactBoard)
                }
            }
    }

    private val realWings: List<RealWing> by lazy {
        LanguageConfig.setLanguage("en")
        val exact = boards.flatMap { board ->
            wingsOn(SudokuGridParser.readPuzzleString(board).also { it.cleanUpCandidates() }, board, exactBoard = true)
        }
        // The API passes only solved digits on, so pencil marks the player removed are missing from it.
        val marked = SudokuGridParser.readPuzzleString(boards[0]).also { it.cleanUpCandidates() }
        exact.filter { it.board == boards[0] && it.name == "VWXYZ_WING" }.forEach { wing ->
            wing.dto.eliminations.forEach { e -> e.cells.forEach { marked.clearCandidate(it, e.digit - 1) } }
        }
        exact + wingsOn(marked, boards[0], exactBoard = false)
    }

    private val patternWings get() = realWings.filter { patternWing.matches(it.name) }

    /** A W-Wing's linking cells may also hold the removed digit, but its proof does not use that. */
    private fun proofCells(data: WingMetadata, digit: Int) =
        if (data.proof == WingProof.W && digit != data.linkDigit) data.pincerCells else data.allCells

    private fun sees(a: Int, b: Int) =
        a != b && (a / 9 == b / 9 || a % 9 == b % 9 || (a / 27 == b / 27 && a % 9 / 3 == b % 9 / 3))

    private fun houses(): List<List<Int>> = (0..8).flatMap { i ->
        listOf((0..80).filter { it / 9 == i }, (0..80).filter { it % 9 == i }, (0..80).filter { it / 27 * 3 + it % 9 / 3 == i })
    }

    private fun render(text: String, locale: String = "en"): String {
        assertTrue(LanguageConfig.setLanguage(locale), "could not load $locale")
        return HintStringInterpolation.interpolate(text)
    }

    private fun removalSteps(steps: List<ExplanationStepDto>) = steps.filter { it.title.contains(".step3.") }

    private fun assertRendersEverywhere(steps: List<ExplanationStepDto>) {
        for (locale in locales) {
            for (text in steps.flatMap { listOf(it.title, it.description) }) {
                val out = render(text, locale)
                assertFalse(out.contains("{{") || out.contains("}}"), "[$locale] placeholder in: $out")
                assertFalse(out.contains("[hints."), "[$locale] missing key: $out")
                assertFalse(out.isBlank(), "[$locale] blank text for $text")
            }
        }
    }

    @Test
    fun `solver reports wings as typed chains that identify each pattern`() {
        assertTrue(realWings.all { it.match is AICMatch }, "a wing is no longer an AICMatch")
        val proofs = patternWings.groupBy({ it.name }, { it.metadata?.proof })
        assertTrue(WingProof.XY in proofs.getValue("XY_WING"))
        assertTrue(WingProof.XYZ in proofs.getValue("XYZ_WING"))
        assertTrue(WingProof.W in proofs.getValue("W_WING"))
        for (name in listOf("WXYZ_WING", "VWXYZ_WING", "UVWXYZ_WING")) {
            assertTrue(WingProof.LOCKED_SET in proofs.getValue(name), name)
        }
    }

    @Test
    fun `pattern cells hold the candidates the text gives them`() {
        for (wing in patternWings) {
            val data = wing.metadata ?: continue
            val removals = wing.dto.eliminations.flatMap { it.cells }
            assertTrue(data.allCells.none { it in removals }, "${wing.label}: a removal cell is part of the pattern")
            for ((digit, cells) in data.positions) {
                val real = proofCells(data, digit).filter { digit in wing.candidates(it) }
                assertTrue(cells.containsAll(real), "${wing.label}: missing a position of $digit")
                if (digit in data.confirmedDigits || wing.exactBoard) assertEquals(real.sorted(), cells.sorted(), wing.label)
            }
            when (data.proof) {
                WingProof.XY -> {
                    val pivot = data.pivotCells.single()
                    val z = wing.dto.eliminations.single().digit
                    assertEquals(2, wing.candidates(pivot).size, wing.label)
                    assertFalse(z in wing.candidates(pivot), wing.label)
                    assertEquals(2, data.pincerCells.size)
                    for (pincer in data.pincerCells) {
                        assertEquals(2, wing.candidates(pincer).size, wing.label)
                        assertTrue(z in wing.candidates(pincer) && sees(pivot, pincer), wing.label)
                    }
                    assertEquals(wing.candidates(pivot), data.pincerCells.flatMap { wing.candidates(it) - z }.toSet(), wing.label)
                }
                WingProof.XYZ -> {
                    val pivot = data.pivotCells.single()
                    val z = wing.dto.eliminations.single().digit
                    assertEquals(3, data.digits.size)
                    assertTrue(data.digits.containsAll(wing.candidates(pivot)), wing.label)
                    if (wing.exactBoard) assertEquals(data.digits.toSet(), wing.candidates(pivot), wing.label)
                    assertEquals(2, data.pincerCells.size)
                    assertTrue(data.pincerCells.all { sees(pivot, it) }, wing.label)
                    // The union of the pincers covers all three digits and they overlap only in Z.
                    if (wing.exactBoard) {
                        val (a, b) = data.pincerCells.map { wing.candidates(it) }
                        assertEquals(setOf(z), a intersect b, wing.label)
                        assertEquals(data.digits.toSet(), a + b, wing.label)
                    }
                }
                WingProof.W -> {
                    val (a, b) = data.pincerCells
                    assertEquals(data.digits.toSet(), wing.candidates(a), wing.label)
                    assertEquals(data.digits.toSet(), wing.candidates(b), wing.label)
                    val ends = data.linkEnds.flatten().toSet()
                    val places = houses().filter { it.containsAll(ends) }
                        .map { house -> house.filter { data.linkDigit in wing.candidates(it) }.toSet() }
                    assertTrue(ends in places, "${wing.label}: ${data.linkDigit} has other places than the link")
                    assertTrue(data.linkEnds[0].all { sees(a, it) } && data.linkEnds[1].all { sees(b, it) }, wing.label)
                }
                WingProof.LOCKED_SET -> {
                    assertEquals(data.digits.size, data.allCells.size, wing.label)
                    assertTrue(data.allCells.all { data.digits.containsAll(wing.candidates(it)) }, wing.label)
                    for (z in wing.dto.eliminations.map { it.digit }) for (other in data.digits - z) {
                        val cells = data.positions.getValue(other)
                        assertTrue(cells.all { x -> cells.all { x == it || sees(x, it) } }, "${wing.label}: $other can repeat")
                    }
                }
            }
        }
    }

    @Test
    fun `targets see exactly the cells the explanation requires`() {
        for (wing in patternWings) {
            val data = wing.metadata ?: continue
            for (elimination in wing.dto.eliminations) for (target in elimination.cells) {
                val z = elimination.digit
                assertTrue(z in wing.candidates(target), wing.label)
                val required = when (data.proof) {
                    WingProof.XY, WingProof.W -> data.pincerCells
                    WingProof.XYZ -> data.pivotCells + data.pincerCells
                    WingProof.LOCKED_SET -> data.allCells.filter { z in wing.candidates(it) }
                }
                assertTrue(required.isNotEmpty() && required.all { sees(target, it) }, "${wing.label}: ${formatCellName(target)}")
                assertTrue(required.any { wing.solution[it] == z - 1 }, "${wing.label}: no required cell is $z in the solution")
            }
        }
        // Proves the wording matters: some targets do not see pattern cells that lack the digit.
        assertTrue(patternWings.any { wing ->
            wing.name == "WXYZ_WING" && wing.metadata != null && wing.dto.eliminations.any { e ->
                e.cells.any { target -> wing.metadata.allCells.any { !sees(target, it) } }
            }
        })
    }

    @Test
    fun `text names the highlighted cells and keeps every digit with its own removals`() {
        for (wing in patternWings) {
            val data = wing.metadata ?: continue
            val steps = wing.dto.explanationSteps
            val first = render(steps[0].description)
            assertEquals(data.allCells.toSet(), steps[0].highlightCells.toSet(), wing.label)
            for (cell in data.allCells) assertTrue(first.contains(formatCellName(cell)), "${wing.label}: $first")
            assertEquals(data.allCells.toSet(), steps[0].colouredCells.map { it.cellIndex }.toSet(), wing.label)
            assertEquals(data.pivotCells, steps[0].colouredCells.filter { it.colourType == "warning" }.map { it.cellIndex })

            val removals = removalSteps(steps)
            assertEquals(wing.dto.eliminations.size, removals.size, wing.label)
            for ((elimination, step) in wing.dto.eliminations.zip(removals)) {
                assertEquals(elimination.cells, step.highlightCells, wing.label)
                assertTrue(render(step.title).contains(elimination.digit.toString()))
                val text = render(step.description)
                val names = elimination.cells.joinToString(", ") { formatCellName(it) }
                assertTrue(text.contains("Remove ${elimination.digit} from $names."), "${wing.label}: $text")
                val removed = step.colouredCandidates.filter { it.colourType == "elimination" }
                assertEquals(elimination.cells, removed.map { it.row * 9 + it.col })
                assertTrue(removed.all { it.candidate == elimination.digit })
                assertTrue(step.colouredCells.none { it.cellIndex in elimination.cells }, "a removal cell is coloured as pattern")
                if (text.contains("still has candidate ${elimination.digit}: ")) {
                    val listed = data.allCells.filter { elimination.digit in wing.candidates(it) }.joinToString(", ") { formatCellName(it) }
                    assertTrue(text.contains("candidate ${elimination.digit}: $listed."), "${wing.label}: $text")
                }
            }
            assertEquals((1..steps.size).toList(), steps.map { it.stepNumber })
        }
        assertTrue(patternWings.any { it.metadata != null && it.dto.eliminations.size > 1 }, "no multi-digit wing was covered")
    }

    @Test
    fun `diagram links and highlights use only candidates on the board`() {
        for (wing in realWings) for (step in wing.dto.explanationSteps) {
            for (end in step.lines.flatMap { listOf(it.from, it.to) }) {
                assertTrue(end.candidate in wing.candidates(end.row * 9 + end.col), "${wing.label}: line to $end")
            }
            if (patternWing.matches(wing.name) && wing.exactBoard) for (c in step.colouredCandidates) {
                assertTrue(c.candidate in wing.candidates(c.row * 9 + c.col), "${wing.label}: highlight $c")
            }
        }
    }

    @Test
    fun `match level drawing never shows more than the steps claim`() {
        // The board falls back to the match's lines and groups when a step has none.
        for (wing in realWings) {
            val dto = wing.dto
            val drawn = dto.lines.flatMap { listOf(it.from, it.to) } + dto.groups.flatMap { it.candidates }
            for (c in drawn) {
                assertTrue(c.candidate in wing.candidates(c.row * 9 + c.col), "${wing.label}: draws $c")
            }
            for (step in dto.explanationSteps) {
                assertEquals(step.lines, dto.lines, wing.label)
                assertEquals(step.groups, dto.groups, wing.label)
            }
        }
        val unverified = patternWings.filter { it.metadata == null && it.name != "W_WING" }
        assertTrue(unverified.isNotEmpty() && unverified.all { it.dto.lines.isEmpty() && it.dto.groups.isEmpty() })
        assertTrue(patternWings.any { it.name == "XYZ_WING" && it.dto.lines.isNotEmpty() }, "no XYZ-Wing lines were covered")
    }

    @Test
    fun `XYZ roles and text survive pencil marks the player removed`() {
        // The hinge R3C3 lost its 3, but only the solved digits are passed on.
        val board = "010084009029060000050729004000200000134895000000317495702400106040070920081002000"
        val grid = SudokuGridParser.readPuzzleString(board).also { it.cleanUpCandidates() }
        val hinge = 20
        val full = (1..9).filter { grid.hasCandidate(hinge, it - 1) }
        assertEquals(listOf(3, 6, 8), full)
        grid.clearCandidate(hinge, 2)
        val wings = wingsOn(grid, board, exactBoard = false).filter { it.metadata?.proof == WingProof.XYZ }
        for (wing in wings) {
            val data = wing.metadata!!
            for (cell in data.allCells) {
                val allowed = data.positions.filterValues { cell in it }.keys
                assertTrue(allowed.containsAll(wing.candidates(cell)), wing.label)
                assertEquals(if (cell in data.pivotCells) 3 else 2, allowed.size, wing.label)
            }
        }
        val reduced = wings.firstOrNull { it.metadata!!.pivotCells == listOf(hinge) }
        assertNotNull(reduced, "the reduced hinge was not reported")
        assertEquals(setOf(6, 8), reduced.candidates(hinge))
        // The text gives upper bounds, not lists the player's board may no longer show.
        for (locale in locales) {
            val key = "{{hints.xyz_wing.step1.description}}"
            val text = render(key, locale)
            assertTrue(text.contains("{X, Y, Z}") && text.contains("{X, Z}") && text.contains("{Y, Z}"), "[$locale] $text")
        }
        val text = render(reduced.dto.explanationSteps[0].description)
        assertTrue(text.contains("centre at most {X, Y, Z}") && !text.contains("must be"), text)
    }

    @Test
    fun `chain wings keep each digit with its cells and stay translated in every locale`() {
        val chains = realWings.filter { it.dto.explanationSteps[0].title.contains(".aic.") }
        val samples = chains.filter { it.dto.eliminations.size > 1 }.distinctBy { it.name } + chains.distinctBy { it.name }
        assertTrue(samples.any { it.dto.eliminations.size > 1 }, "no multi-digit chain wing was covered")
        for (wing in samples) for (locale in locales) {
            val steps = wing.dto.explanationSteps
            val removal = render(steps[2].description, locale)
            val listed = wing.dto.eliminations.map { e -> "• ${e.digit}: ${e.cells.joinToString(", ") { formatCellName(it) }}" }
            assertEquals(listed, removal.lines().filter { it.startsWith("•") }, "[$locale] ${wing.label}")
            assertFalse(Regex("""R\dC\d""").containsMatchIn(removal.lines().filterNot { it.startsWith("•") }.joinToString()), "[$locale] $removal")
            if (locale == "en") continue

            val logic = render(steps[1].description, locale)
            assertFalse(logic.contains("MUST be") || logic.contains("is NOT in"), "[$locale] $logic")
            val links = logic.lines().filter { it.startsWith("•") }
            assertEquals(steps[1].lines.size, links.size, "[$locale] $logic")
            for ((line, link) in steps[1].lines.zip(links)) {
                assertTrue(link.contains(if (line.isStrongLink) Regex("✗ → .*✓") else Regex("✓ → .*✗")), "[$locale] $link")
                val (from, to) = link.split(" → ")
                for ((end, part) in listOf(line.from to from, line.to to to)) {
                    assertTrue(part.contains("(${end.candidate})") && part.contains(formatCellName(end.row * 9 + end.col)), "[$locale] $link")
                }
            }
        }
    }

    @Test
    fun `weak links in XYZ diagrams join the hinge to each pincer on the shared digit`() {
        val xyz = patternWings.filter { it.metadata?.proof == WingProof.XYZ && it.metadata.lines.isNotEmpty() }
        assertTrue(xyz.isNotEmpty())
        for (wing in xyz) {
            val data = wing.metadata!!
            val z = wing.dto.eliminations.single().digit
            assertEquals(data.pincerCells, data.lines.map { it.to.row * 9 + it.to.col })
            for (line in data.lines) {
                assertEquals(data.pivotCells.single(), line.from.row * 9 + line.from.col)
                assertTrue(line.from.candidate == z && line.to.candidate == z && !line.isStrongLink)
            }
        }
    }

    @Test
    fun `sets that include a removal cell get no visibility claim`() {
        val unverified = patternWings.filter { it.metadata == null && it.name != "W_WING" }
        assertTrue(unverified.any { it.name == "XYZ_WING" } && unverified.any { it.name == "WXYZ_WING" })
        for (wing in unverified) {
            val steps = wing.dto.explanationSteps
            assertTrue(steps.all { it.title.contains("hints.generic_wing.") && it.description.contains("hints.generic_wing.") }, wing.label)
            assertTrue(steps.all { it.colouredCells.isEmpty() && it.regions.isEmpty() && it.lines.isEmpty() }, wing.label)
            for (text in steps.flatMap { listOf(render(it.title), render(it.description)) }) {
                assertFalse(Regex("\\bsees?\\b|hinge|pincer", RegexOption.IGNORE_CASE).containsMatchIn(text), "${wing.label}: $text")
            }
        }
    }

    @Test
    fun `other named wings and unusual chains explain the reported links`() {
        val others = realWings.filterNot { patternWing.matches(it.name) }
        assertTrue(others.any { it.name == "L1_WING" }, "no L-Wing found")
        // A chain that returns to its own start is reported as W-Wing but has only one end cell.
        val unusual = patternWings.filter { it.name == "W_WING" && it.metadata == null }
        for (wing in others + unusual) {
            val steps = wing.dto.explanationSteps
            assertTrue(steps[0].title.contains(".aic.") || steps[0].title.contains(".windmill."), "${wing.label}: ${steps[0].title}")
            assertTrue(steps[1].lines.isNotEmpty(), wing.label)
        }
    }

    @Test
    fun `real wing hints render in every locale`() {
        val samples = realWings.distinctBy {
            Triple(it.name, it.metadata?.proof, removalSteps(it.dto.explanationSteps).map { s -> s.description.substringBefore("|") }.toSet())
        }
        assertTrue(samples.mapNotNull { it.metadata?.proof }.toSet().containsAll(WingProof.values().toList()))
        samples.forEach { assertRendersEverywhere(it.dto.explanationSteps) }
        // Cell names survive translation, so the text agrees with the diagram in every locale.
        for (wing in samples.filter { it.metadata != null }) for (locale in locales) {
            val first = render(wing.dto.explanationSteps[0].description, locale)
            for (cell in wing.metadata!!.allCells) assertTrue(first.contains(formatCellName(cell)), "[$locale] $first")
        }
    }

    // ---- Missing and partial metadata ----

    private val removals = listOf(EliminationDto(5, listOf(8)), EliminationDto(7, listOf(17, 26)))
    private val wingNames = listOf(
        "XY-Wing", "XYZ-Wing", "WXYZ-Wing", "VWXYZ-Wing", "UVWXYZ-Wing", "W-Wing", "L(3)-Wing"
    )

    private fun bits(vararg values: Int) = BitSet().apply { values.forEach { set(it) } }

    @Test
    fun `matches without pattern data never invent cells`() {
        val matches = listOf(
            // The solver's generic match keeps active cells and the subset match keeps its own
            // cells and digits. Neither says which cells form a wing.
            TechniqueMatch.create("Unknown", "", 40, 41),
            SubsetMatch.naked(bits(1, 2), bits(40, 41), bits(4))
        )
        for (match in matches) for (name in wingNames) for (eliminations in listOf(removals.take(1), removals)) {
            assertNull(extractWingMetadata(detectWingType(name), match, eliminations))
            val steps = generateWingSteps(name, match, eliminations)
            assertEquals(2 + eliminations.size, steps.size)
            for (step in steps) {
                assertTrue(step.lines.isEmpty() && step.regions.isEmpty() && step.colouredCells.isEmpty(), name)
                assertTrue(step.colouredCandidates.all { it.colourType == "elimination" }, name)
            }
            assertTrue(steps.take(2).all { it.highlightCells.isEmpty() }, name)
            for ((elimination, step) in eliminations.zip(removalSteps(steps))) {
                val text = render(step.description)
                assertEquals(elimination.cells, step.highlightCells)
                for (e in eliminations) for (cell in e.cells) {
                    assertEquals(e == elimination, text.contains(formatCellName(cell)), "$name: $text")
                }
            }
            val before = steps.take(2).joinToString(" ") { render(it.description) }
            assertFalse(Regex("""R\dC\d""").containsMatchIn(before), "$name names a cell: $before")
            for (invented in listOf("the hinge -", "yellow", "green", "highlighted", "wing digits")) {
                assertFalse(before.contains(invented), "$name: '$invented' in $before")
            }
            assertRendersEverywhere(steps)
        }
    }

    @Test
    fun `partial chain data falls back without pattern roles`() {
        // Only part of an XY-Wing: the second pincer is missing.
        val partial = AICMatch(
            "XY-Wing", SimpleAIC.Builder(true).addNode(4, 5).addNode(1, 5).addNode(1, 6).addNode(2, 6).build()
        )
        for (name in listOf("XY-Wing", "XYZ-Wing", "W-Wing")) {
            assertNull(extractWingMetadata(name, partial, removals.take(1)))
            val steps = generateWingSteps(name, partial, removals.take(1))
            assertTrue(steps.all { it.colouredCells.isEmpty() && it.regions.isEmpty() }, name)
            assertFalse(render(steps[0].description).contains("hinge"), name)
            assertRendersEverywhere(steps)
        }

        // Set cells are known, but the removal cell does not see them all: no pattern is claimed.
        val wing = patternWings.first { it.name == "WXYZ_WING" && it.exactBoard && it.metadata != null }
        val digit = wing.dto.eliminations.first().digit
        val blind = (0..80).first { cell -> wing.metadata!!.positions.getValue(digit).none { it == cell || sees(it, cell) } }
        val steps = generateWingSteps("WXYZ-Wing", wing.match, listOf(EliminationDto(digit, listOf(blind))), wing.board)
        assertTrue(steps[0].highlightCells.isEmpty() && steps.all { it.colouredCells.isEmpty() && it.lines.isEmpty() })
        assertRendersEverywhere(steps)

        // Without the board, the chain alone is still enough whenever it proves the pattern.
        val chainOnly = patternWings.mapNotNull { w -> extractWingMetadata(w.type, w.match, w.dto.eliminations)?.let { w to it } }
        assertTrue(chainOnly.any { it.second.proof == WingProof.LOCKED_SET })
        for ((w, data) in chainOnly) for (d in data.confirmedDigits) {
            assertEquals(proofCells(data, d).filter { d in w.candidates(it) }.sorted(), data.positions.getValue(d).sorted(), w.label)
        }
    }

    @Test
    fun `wing type is taken from the whole name`() {
        assertEquals("XY-Wing", detectWingType("Y-Wing"))
        assertEquals("XYZ-Wing", detectWingType("XYZ Wing"))
        assertEquals("TUVWXYZ-Wing", detectWingType("TUVWXYZ-Wing"))
        for (name in listOf("Inverted XY-Wing", "Inverted W-Wing", "ALS-W-Wing", "L(3)-Wing")) assertEquals(name, detectWingType(name))
    }

    @Test
    fun `XYZ-Wing proof and removal rule are complete in every locale`() {
        val wing = patternWings.first { it.metadata?.proof == WingProof.XYZ }
        val steps = wing.dto.explanationSteps
        val english = assertNotNull(render(steps[1].description))
        for (locale in locales) {
            val proof = render(steps[1].description, locale)
            assertEquals(3, proof.lines().count { it.startsWith("•") }, "[$locale] $proof")
            assertTrue(proof.contains("{X, Z}") && proof.contains("{Y, Z}"), "[$locale] $proof")
            if (locale != "en") assertTrue(proof != english, "[$locale] shows English")
        }
        for (key in listOf("xy_wing", "xyz_wing", "wxyz_wing", "w_wing", "generic_wing", "aic")) for (step in 1..3) for (field in listOf("title", "description")) {
            val text = "{{hints.$key.step$step.$field}}"
            val source = render(text)
            for (locale in locales - "en") assertTrue(render(text, locale) != source, "[$locale] $text shows English")
        }
    }
}
