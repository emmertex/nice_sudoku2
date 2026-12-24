package service.hint.techniques

import service.hint.helpers.*
import service.hint.helpers.LanguageKeyBuilder.hintKey
import service.hint.helpers.formatCellName
import service.hint.explanations.generateChainSteps
import sudoku.DataStorage.BasicGrid
import sudoku.displayFormating.SimpleAIC
import sudoku.match.AICMatch
import sudoku.match.TechniqueMatch
import sudoku.read.SudokuGridParser
import dto.*

    /** Which proof the verified pattern cells support. */
    enum class WingProof { XY, XYZ, W, LOCKED_SET }

    /**
     * Pattern cells confirmed by the solver's own chain. Cells are 0-80, digits 1-9.
     */
    data class WingMetadata(
        val proof: WingProof,
        val pivotCells: List<Int> = emptyList(),
        val pincerCells: List<Int> = emptyList(),
        val otherCells: List<Int> = emptyList(),
        val digits: List<Int> = emptyList(),
        /** For each digit, every pattern cell that can hold it. */
        val positions: Map<Int, List<Int>> = emptyMap(),
        /** Digits whose [positions] are all confirmed candidates, not just possible ones. */
        val confirmedDigits: Set<Int> = emptySet(),
        /** W-Wing only: the digit of the strong link and its two ends. */
        val linkDigit: Int? = null,
        val linkEnds: List<List<Int>> = emptyList(),
        val lines: List<LineDto> = emptyList()
    ) {
        val allCells: List<Int> = (pivotCells + pincerCells + otherCells).distinct()
    }

    private val lockedSetWing = Regex("[r-w]*xyz_wing")

    fun detectWingType(techniqueName: String): String {
        val lower = LanguageKeyBuilder.normalizeTechniqueName(techniqueName)
        return when {
            // Whole names only: "inverted_xy_wing" is a longer chain, not an XY-Wing.
            lockedSetWing.matches(lower) -> lower.removeSuffix("_wing").uppercase() + "-Wing"
            lower == "w_wing" -> "W-Wing"
            lower == "xy_wing" || lower == "y_wing" -> "XY-Wing"
            else -> techniqueName
        }
    }

    private fun cellsSee(a: Int, b: Int): Boolean =
        a != b && (a / 9 == b / 9 || a % 9 == b % 9 || (a / 27 == b / 27 && a % 9 / 3 == b % 9 / 3))

    private fun allSeeEachOther(cells: List<Int>): Boolean =
        cells.indices.all { i -> (i + 1 until cells.size).all { j -> cellsSee(cells[i], cells[j]) } }

    /** Every target of [elimination] sees every one of [cells]. */
    private fun targetsSee(elimination: EliminationDto, cells: List<Int>): Boolean =
        cells.isNotEmpty() && elimination.cells.all { target -> cells.all { cellsSee(target, it) } }

    /**
     * Read the pattern cells from the solver's typed chain, or return null when they cannot be
     * confirmed. The solver reports XY- and W-Wings as six-node chains, and the XYZ-Wing family
     * as a chain through two almost locked sets.
     */
    fun extractWingMetadata(
        wingType: String,
        match: TechniqueMatch,
        eliminations: List<EliminationDto>,
        puzzleString: String = ""
    ): WingMetadata? {
        if (match !is AICMatch || eliminations.isEmpty()) return null
        val nodes = match.chain.nodes
        return when {
            wingType == "XY-Wing" -> extractXYWing(match, nodes, eliminations)
            wingType == "W-Wing" -> extractWWing(match, nodes, eliminations)
            lockedSetWing.matches(LanguageKeyBuilder.normalizeTechniqueName(wingType)) ->
                extractLockedSetWing(wingType, match, nodes, eliminations, puzzleString)
            else -> null
        }
    }

    /** The cell of a two-node bivalue link, or null when the nodes are not one plain cell. */
    private fun bivalueCell(a: SimpleAIC.Node, b: SimpleAIC.Node): Int? =
        bitSetToList(a.cells()).singleOrNull()
            ?.takeIf { a.cells() == b.cells() && a.digit() != b.digit() }

    /** (Z=X)pincer-(X=Y)hinge-(Y=Z)pincer */
    private fun extractXYWing(
        match: AICMatch,
        nodes: List<SimpleAIC.Node>,
        eliminations: List<EliminationDto>
    ): WingMetadata? {
        if (nodes.size != 6 || !match.chain.isFirstLinkStrong || nodes.any { it.alsCells() != null }) return null
        val first = bivalueCell(nodes[0], nodes[1]) ?: return null
        val pivot = bivalueCell(nodes[2], nodes[3]) ?: return null
        val second = bivalueCell(nodes[4], nodes[5]) ?: return null
        val (z, x, y) = listOf(nodes[0], nodes[1], nodes[3]).map { it.digit() + 1 }
        val pincers = listOf(first, second)
        val valid = nodes[2].digit() + 1 == x && nodes[4].digit() + 1 == y && nodes[5].digit() + 1 == z &&
            setOf(x, y, z).size == 3 && first != second && pincers.all { cellsSee(pivot, it) } &&
            eliminations.all { it.digit == z && targetsSee(it, pincers) }
        if (!valid) return null
        return WingMetadata(
            proof = WingProof.XY,
            pivotCells = listOf(pivot),
            pincerCells = pincers,
            digits = listOf(x, y, z).sorted(),
            positions = mapOf(x to listOf(first, pivot), y to listOf(pivot, second), z to pincers),
            confirmedDigits = setOf(x, y, z),
            lines = extractAICVisualData(match).first
        )
    }

    /** (Z=X)cell-(X)link=(X)link-(X=Z)cell */
    private fun extractWWing(
        match: AICMatch,
        nodes: List<SimpleAIC.Node>,
        eliminations: List<EliminationDto>
    ): WingMetadata? {
        if (nodes.size != 6 || !match.chain.isFirstLinkStrong || nodes.any { it.alsCells() != null }) return null
        val first = bivalueCell(nodes[0], nodes[1]) ?: return null
        val second = bivalueCell(nodes[4], nodes[5]) ?: return null
        val z = nodes[0].digit() + 1
        val x = nodes[1].digit() + 1
        val ends = listOf(nodes[2], nodes[3]).map { bitSetToList(it.cells()) }
        val pair = listOf(first, second)
        val valid = nodes[5].digit() + 1 == z && (2..4).all { nodes[it].digit() + 1 == x } &&
            // The solver also reports chains that return to their own start or run through the
            // matching cells. Those are real chains, but not the W-Wing described in the text.
            first != second && ends.flatten().none { it in pair } && ends[0].none { it in ends[1] } &&
            ends[0].all { cellsSee(first, it) } && ends[1].all { cellsSee(second, it) } &&
            eliminations.all { it.digit == z && targetsSee(it, pair) }
        if (!valid) return null
        return WingMetadata(
            proof = WingProof.W,
            pincerCells = pair,
            otherCells = ends.flatten(),
            digits = listOf(x, z).sorted(),
            positions = mapOf(z to pair, x to pair + ends.flatten()),
            confirmedDigits = setOf(x, z),
            linkDigit = x,
            linkEnds = ends,
            lines = extractAICVisualData(match).first
        )
    }

    /**
     * XYZ-Wing and larger: N cells limited to N digits. If every digit except Z can fill only one
     * of the cells, one of them must be Z. The chain and the grid give an upper bound for each
     * cell's candidates, so a proof that holds for the bound also holds for the real candidates.
     */
    private fun extractLockedSetWing(
        wingType: String,
        match: AICMatch,
        nodes: List<SimpleAIC.Node>,
        eliminations: List<EliminationDto>,
        puzzleString: String
    ): WingMetadata? {
        val sets = nodes.filter { it.alsCells() != null && it.alsDigits() != null }
        if (nodes.size != 4 || sets != listOf(nodes[1], nodes[3])) return null
        val cells = sets.flatMap { bitSetToList(it.alsCells()) }.distinct().sorted()
        val digits = sets.flatMap { bitSetToList(it.alsDigits()) }.distinct().sorted()
        if (cells.size != digits.size || cells.size != wingType.length - "-Wing".length) return null

        val grid = readGrid(puzzleString)
        val possible = cells.associateWith { cell ->
            digits.filter { grid == null || grid.hasCandidate(cell, it) }.toMutableSet()
        }
        val confirmed = mutableSetOf<Pair<Int, Int>>()
        for (index in listOf(1, 3)) {
            val setCells = bitSetToList(nodes[index].alsCells())
            val setDigits = bitSetToList(nodes[index].alsDigits())
            setCells.forEach { possible.getValue(it).retainAll(setDigits) }
            // Each end of the strong link inside a set lists all of that digit's cells in the set.
            for (node in listOf(nodes[index - 1], nodes[index])) {
                val nodeCells = bitSetToList(node.cells())
                if (!setCells.containsAll(nodeCells) || node.digit() !in setDigits) return null
                nodeCells.forEach { confirmed.add(it to node.digit()) }
                (setCells - nodeCells).forEach { possible.getValue(it).remove(node.digit()) }
            }
        }
        // A digit of a set with only one possible cell left must be a candidate there.
        for (set in sets) {
            for (digit in bitSetToList(set.alsDigits())) {
                bitSetToList(set.alsCells()).singleOrNull { digit in possible.getValue(it) }
                    ?.let { confirmed.add(it to digit) }
            }
        }
        val positions = digits.associateWith { digit -> cells.filter { digit in possible.getValue(it) } }
        val valid = eliminations.all { elimination ->
            val z = elimination.digit - 1
            z in digits && targetsSee(elimination, positions.getValue(z)) &&
                (digits - z).all { allSeeEachOther(positions.getValue(it)) }
        }
        if (!valid) return null

        val metadata = WingMetadata(
            proof = WingProof.LOCKED_SET,
            otherCells = cells,
            digits = digits.map { it + 1 },
            positions = positions.mapKeys { it.key + 1 },
            confirmedDigits = digits.filter { digit -> positions.getValue(digit).all { (it to digit) in confirmed } }
                .map { it + 1 }.toSet(),
            lines = if (nodes.first().digit() == nodes.last().digit()) extractAICVisualData(match).first else emptyList()
        )
        return if (cells.size == 3) withXYZRoles(metadata, eliminations) else metadata
    }

    /**
     * Name the hinge {X,Y,Z} and pincers {X,Z}, {Y,Z}. The lists are upper bounds: pencil marks the
     * player removed are unknown here. The roles and the proof hold for any smaller lists too, and
     * the text says so.
     */
    private fun withXYZRoles(metadata: WingMetadata, eliminations: List<EliminationDto>): WingMetadata {
        val z = eliminations.map { it.digit }.distinct().singleOrNull() ?: return metadata
        val candidates = metadata.allCells.associateWith { cell ->
            metadata.positions.filterValues { cell in it }.keys
        }
        val pivot = candidates.entries.singleOrNull { it.value.size == 3 }?.key ?: return metadata
        val pincers = (candidates.keys - pivot).toList()
        val hasRoles = pincers.all { candidates.getValue(it).size == 2 && z in candidates.getValue(it) && cellsSee(pivot, it) } &&
            candidates.getValue(pincers[0]) != candidates.getValue(pincers[1])
        if (!hasRoles) return metadata
        return metadata.copy(
            proof = WingProof.XYZ,
            pivotCells = listOf(pivot),
            pincerCells = pincers,
            otherCells = emptyList(),
            lines = if (z !in metadata.confirmedDigits) emptyList() else pincers.map { pincer ->
                LineDto(
                    from = CandidateLocationDto(pivot / 9, pivot % 9, z),
                    to = CandidateLocationDto(pincer / 9, pincer % 9, z),
                    isStrongLink = false,
                    lineType = "wing-xyz"
                )
            }
        )
    }

    /** A chain of candidates only, without locked sets. */
    private fun isPlainChain(match: AICMatch): Boolean = match.chain.nodes.none { it.alsCells() != null }

    /**
     * Match-level drawing for wings. The board shows it whenever a step has no lines or groups of
     * its own, so it must not contain more than the steps claim. The raw locked-set groups list
     * every digit of the set in every cell, including candidates the cells do not have.
     */
    fun extractWingVisualData(
        techniqueName: String,
        match: AICMatch,
        eliminations: List<EliminationDto>,
        puzzleString: String
    ): Triple<List<LineDto>, List<GroupDto>, String?> {
        val chainData = extractAICVisualData(match)
        val metadata = extractWingMetadata(detectWingType(techniqueName), match, eliminations, puzzleString)
        if (metadata == null && isPlainChain(match)) return chainData
        return Triple(metadata?.lines.orEmpty(), emptyList(), chainData.third)
    }

    private fun readGrid(puzzleString: String): BasicGrid? = try {
        if (puzzleString.length < 81) null
        else SudokuGridParser.readPuzzleString(puzzleString).also { it.cleanUpCandidates() }
    } catch (_: Exception) {
        null
    }

    fun buildWingRegions(pivotCells: List<Int>, pincerCells: List<Int>): List<ColouredRegionDto> {
        val regions = mutableSetOf<Pair<String, Int>>()

        for (pivot in pivotCells) {
            val pivotRow = pivot / 9
            val pivotCol = pivot % 9
            val pivotBox = (pivotRow / 3) * 3 + (pivotCol / 3)

            for (pincer in pincerCells) {
                val row = pincer / 9
                val col = pincer % 9
                val box = (row / 3) * 3 + (col / 3)

                if (row == pivotRow) regions.add("row" to row)
                if (col == pivotCol) regions.add("column" to col)
                if (box == pivotBox) regions.add("box" to box)
            }
        }

        return regions.map { (type, index) -> ColouredRegionDto(type, index, "primary") }
    }

    fun generateWingSteps(
        techniqueName: String,
        match: TechniqueMatch,
        eliminations: List<EliminationDto>,
        puzzleString: String = ""
    ): List<ExplanationStepDto> {
        val steps = mutableListOf<ExplanationStepDto>()
        val wingType = detectWingType(techniqueName)
        val metadata = extractWingMetadata(wingType, match, eliminations, puzzleString)

        // Other named wings are plain chains. Explain the links the solver reported instead of
        // describing a pattern that was not confirmed.
        if (metadata == null && match is AICMatch && isPlainChain(match)) {
            return generateChainSteps(techniqueName, match, eliminations)
        }

        val eliminationCells = eliminations.flatMap { it.cells }.distinct()
        val targetDigits = eliminations.map { it.digit }.distinct()
        val targetDigitText = targetDigits.joinToString(", ").ifEmpty { "the shared digit" }

        val pivotCells = metadata?.pivotCells.orEmpty()
        val pincerCells = metadata?.pincerCells.orEmpty()
        val wingCells = metadata?.allCells.orEmpty()
        val wingLines = metadata?.lines.orEmpty()
        val linkRegions = buildWingRegions(pivotCells, pincerCells)

        // Yellow for the hinge, green for pincers, blue for other pattern cells
        val colouredCells = pivotCells.map { ColouredCellDto(it, "warning") } +
            pincerCells.map { ColouredCellDto(it, "target") } +
            metadata?.otherCells.orEmpty().map { ColouredCellDto(it, "primary") }

        // Green marks the digit that must land in the pattern, yellow the digits that force it there
        val wingCandidates = metadata?.positions.orEmpty().flatMap { (digit, cells) ->
            cells.map { ColouredCandidateDto(it / 9, it % 9, digit, if (digit in targetDigits) "target" else "highlight") }
        }

        val wingKey = when {
            // The solver can report sets that contain the removal cell itself. The visibility rules
            // of the named wings are not true for those, so only the generic text fits.
            metadata == null && match is AICMatch -> "generic_wing"
            wingType == "XY-Wing" -> "xy_wing"
            wingType == "XYZ-Wing" -> "xyz_wing"
            wingType == "WXYZ-Wing" -> "wxyz_wing"
            wingType == "W-Wing" -> "w_wing"
            else -> "generic_wing"
        }

        fun names(cells: List<Int>, separator: String = ", ") = cells.joinToString(separator) { formatCellName(it) }

        steps.add(
            ExplanationStepDto(
                stepNumber = 1,
                title = hintKey(wingKey, 1, "title",
                    "wingType" to wingType
                ),
                description = when (metadata?.proof) {
                    WingProof.XY -> hintKey("xy_wing", 1, "description",
                        "pivotName" to names(pivotCells),
                        "pincerNamesText" to names(pincerCells),
                        "targetDigitText" to targetDigitText
                    )
                    WingProof.XYZ -> hintKey("xyz_wing", 1, "description",
                        "pivotName" to names(pivotCells),
                        "pincerNamesText" to names(pincerCells),
                        "targetDigitText" to targetDigitText,
                        "wingDigitText" to metadata.digits.joinToString(", ")
                    )
                    WingProof.W -> hintKey("w_wing", 1, "descriptionCells",
                        "pincerNamesText" to names(pincerCells),
                        "wingDigitText" to metadata.digits.joinToString(", "),
                        "targetDigitText" to targetDigitText,
                        "linkDigit" to metadata.linkDigit.toString(),
                        "linkA" to names(metadata.linkEnds[0], "/"),
                        "linkB" to names(metadata.linkEnds[1], "/")
                    )
                    WingProof.LOCKED_SET -> hintKey("generic_wing", 1, "descriptionCells",
                        "wingType" to wingType,
                        "count" to wingCells.size.toString(),
                        "cells" to names(wingCells),
                        "digits" to metadata.digits.joinToString(", "),
                        "targetDigitText" to targetDigitText
                    )
                    null -> when (wingKey) {
                        "xy_wing" -> hintKey("xy_wing", 1, "descriptionPattern", "targetDigitText" to targetDigitText)
                        "xyz_wing" -> hintKey("xyz_wing", 1, "descriptionPattern", "targetDigitText" to targetDigitText)
                        "wxyz_wing" -> hintKey("wxyz_wing", 1, "description", "targetDigitText" to targetDigitText)
                        "w_wing" -> hintKey("w_wing", 1, "description", "targetDigitText" to targetDigitText)
                        else -> hintKey("generic_wing", 1, "description", "wingType" to wingType)
                    }
                },
                highlightCells = wingCells,
                regions = linkRegions,
                colouredCells = colouredCells,
                colouredCandidates = wingCandidates,
                lines = wingLines
            )
        )

        // Step 2: Explain WHY the elimination works
        if (eliminationCells.isNotEmpty()) {
            steps.add(
                ExplanationStepDto(
                    stepNumber = 2,
                    title = hintKey(wingKey, 2, "title"),
                    description = if (metadata?.proof == WingProof.LOCKED_SET) {
                        hintKey("generic_wing", 2, "descriptionCells",
                            "targetDigitText" to targetDigitText,
                            "count" to wingCells.size.toString(),
                            "otherCount" to (wingCells.size - 1).toString()
                        )
                    } else {
                        hintKey(wingKey, 2, "description",
                            "targetDigitText" to targetDigitText
                        )
                    },
                    highlightCells = pincerCells.ifEmpty { wingCells },
                    regions = linkRegions,
                    colouredCells = colouredCells,
                    colouredCandidates = wingCandidates,
                    lines = wingLines
                )
            )
        }

        // Step 3: Make the elimination, one step per digit so each digit keeps its own cells
        for (elimination in eliminations.filter { it.cells.isNotEmpty() }) {
            val digit = elimination.digit
            val patternCells = metadata?.positions?.get(digit).orEmpty()
            val listsPatternCells = metadata?.proof == WingProof.LOCKED_SET && digit in metadata.confirmedDigits

            steps.add(
                ExplanationStepDto(
                    stepNumber = steps.size + 1,
                    title = hintKey(wingKey, 3, "title",
                        "digit" to digit.toString()
                    ),
                    // Each wing family has its own visibility requirement.
                    description = when {
                        listsPatternCells -> hintKey("generic_wing", 3, "descriptionCells",
                            "cells" to names(elimination.cells),
                            "digit" to digit.toString(),
                            "patternCells" to names(patternCells)
                        )
                        // Three cells without hinge and pincer roles
                        metadata?.proof == WingProof.LOCKED_SET && wingType == "XYZ-Wing" ->
                            hintKey("generic_wing", 3, "description",
                                "cells" to names(elimination.cells),
                                "digit" to digit.toString()
                            )
                        else -> hintKey(wingKey, 3, "description",
                            "cells" to names(elimination.cells),
                            "digit" to digit.toString()
                        )
                    },
                    highlightCells = elimination.cells,
                    regions = linkRegions,
                    colouredCells = colouredCells,
                    colouredCandidates = wingCandidates + eliminationCandidates(listOf(elimination)),
                    lines = wingLines
                )
            )
        }

        return steps
    }
