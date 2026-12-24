import domain.DifficultyCategory
import domain.PuzzleDefinition
import domain.SavedGameState
import domain.getLocalizedDisplayName
import i18n.LanguageConfig

/** A destructive action waiting for the player to confirm it. */
internal class ConfirmRequest(
    val title: String,
    val message: String,
    val confirmLabel: String,
    val onConfirm: () -> Unit
)

/** What to offer once a category has no unstarted puzzles. */
internal class NextGameOffer(
    val category: DifficultyCategory,
    val allCompleted: Boolean,
    val resumable: SavedGameState?,
    val suggestion: PuzzleDefinition?
)

/** Puzzles with no saved game, in library order. */
internal fun unstartedPuzzles(puzzles: List<PuzzleDefinition>, savedIds: Set<String>): List<PuzzleDefinition> =
    puzzles.filter { it.id !in savedIds }

/** Other bundled categories in the order to suggest them: harder first, then progressively easier. */
internal fun categoriesToTryAfter(category: DifficultyCategory): List<DifficultyCategory> {
    val bundled = DifficultyCategory.entries.filter { it != DifficultyCategory.CUSTOM }
    // Custom puzzles have no rank, so continue from the default difficulty.
    val harderFrom = if (category == DifficultyCategory.CUSTOM) bundled.indexOf(DifficultyCategory.EASY)
        else bundled.indexOf(category) + 1
    return bundled.drop(harderFrom) + bundled.take(harderFrom).reversed().filter { it != category }
}

/** A localized string with its {{category}} placeholder filled in. */
internal fun categoryString(key: String, category: DifficultyCategory): String =
    LanguageConfig.getString(key).replace("{{category}}", category.getLocalizedDisplayName())
