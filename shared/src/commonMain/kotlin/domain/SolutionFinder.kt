package domain

/**
 * Finds the solution of a puzzle only when that solution is provably unique.
 *
 * Mistake checking compares placements against a single stored solution, which is only fair when the
 * puzzle has exactly one. The search is bounded so an adversarial import cannot stall the UI; sparse
 * 17-clue puzzles, the hardest realistic imports, need up to a few hundred thousand nodes.
 */
object SolutionFinder {
    private const val MAX_NODES = 1_000_000
    private const val ALL = 0x1FF

    /** @return the 81-digit solution, or null if there is none, more than one, or the search budget runs out */
    fun uniqueSolution(puzzle: String, maxNodes: Int = MAX_NODES): String? {
        if (puzzle.length != 81) return null
        val values = IntArray(81)
        val rows = IntArray(9)
        val cols = IntArray(9)
        val boxes = IntArray(9)
        for (i in 0 until 81) {
            val digit = if (puzzle[i] == '.') 0 else puzzle[i].digitToIntOrNull() ?: return null
            if (digit == 0) continue
            val bit = 1 shl (digit - 1)
            val row = i / 9
            val col = i % 9
            val box = row / 3 * 3 + col / 3
            if ((rows[row] or cols[col] or boxes[box]) and bit != 0) return null
            values[i] = digit
            rows[row] = rows[row] or bit
            cols[col] = cols[col] or bit
            boxes[box] = boxes[box] or bit
        }

        var nodes = 0
        var found: String? = null
        var ambiguous = false

        // Always branches on the cell with the fewest candidates; stops at the second solution.
        fun search() {
            if (++nodes > maxNodes) { ambiguous = true; return }
            var best = -1
            var bestMask = 0
            var bestCount = 10
            for (i in 0 until 81) {
                if (values[i] != 0) continue
                val mask = ALL and (rows[i / 9] or cols[i % 9] or boxes[i / 27 * 3 + i % 9 / 3]).inv()
                val count = mask.countOneBits()
                if (count < bestCount) { best = i; bestMask = mask; bestCount = count }
                if (count <= 1) break
            }
            if (best < 0) {
                if (found != null) ambiguous = true else found = values.joinToString("")
                return
            }
            val row = best / 9
            val col = best % 9
            val box = row / 3 * 3 + col / 3
            for (digit in 1..9) {
                val bit = 1 shl (digit - 1)
                if (bestMask and bit == 0) continue
                values[best] = digit
                rows[row] = rows[row] or bit
                cols[col] = cols[col] or bit
                boxes[box] = boxes[box] or bit
                search()
                values[best] = 0
                rows[row] = rows[row] and bit.inv()
                cols[col] = cols[col] and bit.inv()
                boxes[box] = boxes[box] and bit.inv()
                if (ambiguous) return
            }
        }
        search()
        return if (ambiguous) null else found
    }
}
