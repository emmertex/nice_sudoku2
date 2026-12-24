package domain.learn

enum class Tier { BEGINNER, EASY, MEDIUM, TOUGH, HARD, EXPERT, DIABOLICAL }

enum class Family { SINGLES, LOCKED, SUBSETS, FISH, SINGLE_DIGIT, WINGS, COLOURING, UNIQUENESS, CHAINS, SETS }

/**
 * An entry of the technique guide.
 *
 * @property id never changes: learning progress and exercises refer to it
 * @property english the usual English name, by which players may search in any language
 * @property solverNames every name under which the hint solver reports this technique, normalized
 * @property course whether there is a lesson with exercises. The others are reference entries
 */
class TechniqueEntry(
    val id: String, val tier: Tier, val family: Family, val english: String,
    val solverNames: Set<String>, val course: Boolean = false
)

/** All techniques of the guide, in order of difficulty. The names used by the solver lead to exactly one entry each. */
object TechniqueCatalog {
    private fun entry(id: String, tier: Tier, family: Family, english: String, vararg names: String, course: Boolean = false) =
        TechniqueEntry(id, tier, family, english, (names.toList() + english).map(::normalized).toSet(), course)

    val entries: List<TechniqueEntry> = listOf(
        entry("naked-single", Tier.BEGINNER, Family.SINGLES, "Naked Single", "Naked Singles", course = true),
        entry("hidden-single", Tier.BEGINNER, Family.SINGLES, "Hidden Single", "Hidden Singles", course = true),
        entry("pointing", Tier.BEGINNER, Family.LOCKED, "Pointing", "Pointing Candidates", "Pointing Pairs", course = true),
        // The solver's general name for both directions is only used for this one in the hint priorities
        entry("claiming", Tier.BEGINNER, Family.LOCKED, "Claiming", "Claiming Candidates", "Box/Line Reduction", "Box/Line Reductions", course = true),
        entry("naked-pair", Tier.EASY, Family.SUBSETS, "Naked Pair", "Naked Pairs", "Locked Pairs", "Locked Naked Pair", course = true),
        entry("naked-triple", Tier.EASY, Family.SUBSETS, "Naked Triple", "Naked Triples", "Locked Naked Triple", course = true),
        entry("hidden-pair", Tier.EASY, Family.SUBSETS, "Hidden Pair", "Hidden Pairs", "Locked Pair", "Locked Hidden Pair", course = true),
        entry("hidden-triple", Tier.MEDIUM, Family.SUBSETS, "Hidden Triple", "Hidden Triples", "Locked Hidden Triple", course = true),
        entry("naked-quadruple", Tier.MEDIUM, Family.SUBSETS, "Naked Quadruple", "Naked Quadruples", "Locked Quadruples", course = true),
        entry("hidden-quadruple", Tier.MEDIUM, Family.SUBSETS, "Hidden Quadruple", "Hidden Quadruples", course = true),
        entry("x-wing", Tier.TOUGH, Family.FISH, "X-Wing", "X-Wing Fish", course = true),
        entry("skyscraper", Tier.TOUGH, Family.SINGLE_DIGIT, "Skyscraper", "Skyscraper Fish", course = true),
        entry("two-string-kite", Tier.TOUGH, Family.SINGLE_DIGIT, "2-String Kite", "Two String Kite Fish", "2-String Kite Fish", course = true),
        entry("finned-x-wing", Tier.TOUGH, Family.FISH, "Finned X-Wing", "Finned X-Wing Fish"),
        entry("sashimi-x-wing", Tier.TOUGH, Family.FISH, "Sashimi X-Wing", "Sashimi X-Wing Fish"),
        entry("simple-colouring", Tier.HARD, Family.COLOURING, "Simple Colouring", "Simple Coloring"),
        entry("unique-rectangle", Tier.HARD, Family.UNIQUENESS, "Unique Rectangle", "Unique Rectangles",
            "UR Type 1", "UR Type 1.1", "UR Type 2", "UR Type 3", "UR Type 4", "UR Type 5", "UR Type 6"),
        entry("bug", Tier.HARD, Family.UNIQUENESS, "BUG", "Bivalue Universal Grave"),
        entry("xy-wing", Tier.HARD, Family.WINGS, "XY-Wing", "Y-Wing", course = true),
        entry("w-wing", Tier.HARD, Family.WINGS, "W-Wing"),
        entry("empty-rectangle", Tier.HARD, Family.SINGLE_DIGIT, "Empty Rectangle", "Empty Rectangles"),
        entry("swordfish", Tier.HARD, Family.FISH, "Swordfish", "Swordfish Fish", course = true),
        entry("finned-swordfish", Tier.HARD, Family.FISH, "Finned Swordfish", "Finned Swordfish Fish"),
        entry("xyz-wing", Tier.EXPERT, Family.WINGS, "XYZ-Wing", course = true),
        entry("x-cycles", Tier.EXPERT, Family.CHAINS, "X-Cycles", "X-Cycle", "Grouped X-Cycles"),
        entry("xy-chain", Tier.EXPERT, Family.CHAINS, "XY-Chain", "XY-Chains", "XY-Chain (Type 1)", "XY-Chains: Type 1", "XY-Chains TypeOne"),
        entry("wxyz-wing", Tier.EXPERT, Family.WINGS, "WXYZ-Wing", "VWXYZ-Wing", "UVWXYZ-Wing"),
        entry("jellyfish", Tier.EXPERT, Family.FISH, "Jellyfish", "Jellyfish Fish", "Finned Jellyfish", "Finned Jellyfish Fish"),
        entry("medusa", Tier.EXPERT, Family.COLOURING, "3D Medusa", "Medusa 3D", "Three D Medusa"),
        entry("franken-fish", Tier.DIABOLICAL, Family.FISH, "Franken and Mutant Fish", "Franken X-Wing", "Franken X-Wing Fish",
            "Finned Franken X-Wing", "Finned Franken X-Wing Fish", "Finned Mutant X-Wing", "Finned Mutant X-Wing Fish",
            "Franken Swordfish", "Franken Swordfish Fish"),
        // The named wings of this group are short alternating chains, not patterns of their own
        entry("aic", Tier.DIABOLICAL, Family.CHAINS, "Alternating Inference Chain", "AIC", "Alternating Inference Chains", "AIC Type 1", "AIC Type 2",
            "AIC Type One", "AIC Type Two", "Ring", "AIC Ring", "L-Wing", "L(3)-Wing", "L3 Wing", "Split-Wing", "Strong-Wing (Windmill)", "Strong Wing",
            "Inverted H(3)-Wing", "inverted L(3) Wings", "Inverted M(3)-Wing", "H(1)-Wing", "M(3)-Wing", "Hidden XY: Type 1", "Hidden XY (Type 1)", "Hidden XY TypeOne"),
        entry("almost-locked-sets", Tier.DIABOLICAL, Family.SETS, "Almost Locked Sets", "ALS", "ALS-XZ", "ALS-XY", "ALS-Chain", "AIC + ALS", "AIC with ALS"),
        entry("sue-de-coq", Tier.DIABOLICAL, Family.SETS, "Sue de Coq"),
        entry("forcing-chains", Tier.DIABOLICAL, Family.CHAINS, "Forcing Chains", "Forcing Nets"),
        entry("nishio", Tier.DIABOLICAL, Family.CHAINS, "Nishio")
    )

    val courses: List<TechniqueEntry> = entries.filter { it.course }

    private val byId = entries.associateBy { it.id }
    private val byName = entries.flatMap { entry -> entry.solverNames.map { it to entry } }.toMap()

    fun normalized(name: String): String = name.uppercase().map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")
        .replace(Regex("_+"), "_").trim('_')

    fun byId(id: String): TechniqueEntry? = byId[id]

    /**
     * The entry for a technique as the solver names it. Null for names that are ambiguous ("Finned" alone, "Locked
     * Triples" for both kinds) or that the guide does not cover: those get no link rather than a wrong one.
     */
    fun ofSolver(name: String): TechniqueEntry? = byName[normalized(name)]
}
