package com.sbhatla.fourkw.domain

import kotlin.math.abs

/**
 * Something time can be filed under. Identity is the persisted [id]; the label and colour can be
 * edited, so two instances with the same id are the same category whatever they look like.
 */
class Category(val id: String, val label: String, val argb: Long, val position: Int) {
    override fun equals(other: Any?): Boolean = other is Category && other.id == id
    override fun hashCode(): Int = id.hashCode()
    override fun toString(): String = "Category($id)"
}

/**
 * An optional refinement of a [Category]. [argb] is what is drawn: the owner's [customArgb] when set,
 * otherwise a shade of the category colour, so a day still reads by category first.
 */
class Subcategory(
    val id: String,
    val category: Category,
    val label: String,
    val argb: Long,
    val customArgb: Long?,
    val position: Int,
) {
    override fun equals(other: Any?): Boolean = other is Subcategory && other.id == id
    override fun hashCode(): Int = id.hashCode()
    override fun toString(): String = "Subcategory($id)"
}

/** A category as stored. */
data class CategoryRow(val id: String, val label: String, val argb: Long, val position: Int)

/** A subcategory as stored; a null [argb] means "a shade of the category". */
data class SubcategoryRow(val id: String, val categoryId: String, val label: String, val argb: Long?, val position: Int)

/** Ids the app itself depends on. They always exist: built-ins are added back on every start and can't be deleted. */
object Builtin {
    const val WORK = "work"
    const val SOCIAL = "social"
    const val HEALTH = "health"
    const val VACATION = "vacation"
    const val ERRANDS = "errands"
    const val LEARNING = "learning"
    const val HOBBY = "hobby"
    const val MEALS = "meals"
    const val RELAX = "relax"
    const val SLEEP = "sleep"
    const val SCREEN = "screen"
    const val OTHER = "other"

    const val GOING_OUT = "going-out"
    const val FRIENDS = "friends"
    const val CALLS = "calls"
    const val GYM = "gym"
    const val YOUTUBE = "youtube"
    const val INSTAGRAM = "instagram"

    /** Time in front of these apps is filed under the subcategory automatically. */
    val APP_SUBCATEGORIES: Map<String, String> = mapOf(
        "com.google.android.youtube" to YOUTUBE,
        "com.instagram.android" to INSTAGRAM,
        "com.instagram.lite" to INSTAGRAM,
    )

    val CATEGORIES: List<CategoryRow> = listOf(
        CategoryRow(WORK, "Work", 0xFF4C8DF6, 0),
        CategoryRow(SOCIAL, "Social", 0xFFFF8A3D, 1),
        CategoryRow(HEALTH, "Health", 0xFF3DD68C, 2),
        CategoryRow(VACATION, "Vacation", 0xFF2EC4C9, 3),
        CategoryRow(ERRANDS, "Errands", 0xFFAF8B5E, 4),
        CategoryRow(LEARNING, "Learning", 0xFF55C6F4, 5),
        CategoryRow(HOBBY, "Hobbies", 0xFFFF6FA8, 6),
        CategoryRow(MEALS, "Meals", 0xFFF2C94C, 7),
        CategoryRow(RELAX, "Relaxing", 0xFFA3E048, 8),
        CategoryRow(SLEEP, "Sleep", 0xFF34405A, 9),
        CategoryRow(SCREEN, "Screen time", 0xFF8C9BAB, 10),
        CategoryRow(OTHER, "Other", 0xFF807973, 11),
    )

    val SUBCATEGORIES: List<SubcategoryRow> = listOf(
        SubcategoryRow("working", WORK, "Working", null, 0),
        SubcategoryRow("office", WORK, "Office", null, 1),
        SubcategoryRow("commute", WORK, "Commute", null, 2),
        SubcategoryRow(GOING_OUT, SOCIAL, "Going out", null, 0),
        SubcategoryRow(FRIENDS, SOCIAL, "Friends", null, 1),
        SubcategoryRow("family", SOCIAL, "Family", null, 2),
        SubcategoryRow(CALLS, SOCIAL, "Calls", null, 3),
        SubcategoryRow(GYM, HEALTH, "Gym", null, 0),
        SubcategoryRow("walk", HEALTH, "Walk", null, 1),
        SubcategoryRow("running", HEALTH, "Running", null, 2),
        SubcategoryRow("exercise", HEALTH, "Exercise", null, 3),
        SubcategoryRow("paperwork", ERRANDS, "Paperwork", null, 0),
        SubcategoryRow("groceries", ERRANDS, "Groceries", null, 1),
        SubcategoryRow("shopping", ERRANDS, "Shopping", null, 2),
        SubcategoryRow("chores", ERRANDS, "Chores", null, 3),
        SubcategoryRow(YOUTUBE, SCREEN, "YouTube", null, 0),
        SubcategoryRow(INSTAGRAM, SCREEN, "Instagram", null, 1),
    )
}

/** The categories and subcategories in effect, resolved from what is stored. */
class Catalog(categoryRows: List<CategoryRow>, subcategoryRows: List<SubcategoryRow>) {
    val categories: List<Category> = categoryRows.sortedBy { it.position }.map { Category(it.id, it.label, it.argb, it.position) }
    private val categoriesById = categories.associateBy { it.id }

    private val subcategoriesByCategory: Map<Category, List<Subcategory>> = subcategoryRows
        .filter { it.categoryId in categoriesById }
        .groupBy { categoriesById.getValue(it.categoryId) }
        .mapValues { (category, rows) ->
            rows.sortedBy { it.position }.mapIndexed { i, row ->
                Subcategory(row.id, category, row.label, row.argb ?: Shades.of(category.argb, i), row.argb, row.position)
            }
        }
    private val subcategoriesById = subcategoriesByCategory.values.flatten().associateBy { it.id }

    /** Unknown ids (a category that no longer exists) read as Other. */
    fun category(id: String): Category = categoriesById[id] ?: categoriesById.getValue(Builtin.OTHER)

    fun subcategory(id: String?): Subcategory? = id?.let { subcategoriesById[it] }

    fun subcategoriesOf(category: Category): List<Subcategory> = subcategoriesByCategory[category].orEmpty()

    fun forPackage(packageName: String): Subcategory? = subcategory(Builtin.APP_SUBCATEGORIES[packageName])

    companion object {
        val DEFAULT = Catalog(Builtin.CATEGORIES, Builtin.SUBCATEGORIES)
    }
}

/**
 * What the owner picks colours from. A category takes a hue from the hue line, every hue at one
 * lightness and chroma; a subcategory takes a lightness from its category's shade line, the
 * category's own hue and chroma from light to dark. sRGB lowers chroma where it must.
 */
object Palette {
    /** Two colours closer than this in OKLab are too easily confused on the timeline. */
    const val MIN_DISTANCE = 0.05
    const val HUE_LIGHTNESS = 0.72
    const val CHROMA = 0.16

    /** On the hue line, two vivid colours whose hues are closer than this read as the same colour. */
    const val MIN_HUE_GAP = 15.0

    /** Below this chroma a colour is a grey, and its hue says nothing. */
    private const val GREY_CHROMA = 0.05

    /**
     * Whether [a] and [b] are too alike to tell apart on the timeline. On the hue line ([byHue]) a vivid
     * pick must also keep [MIN_HUE_GAP] from every vivid colour, since lightness there is fixed.
     */
    fun clashes(a: Long, b: Long, byHue: Boolean): Boolean {
        if (Oklch.distance(a, b) < MIN_DISTANCE) return true
        if (!byHue) return false
        val p = Oklch.fromArgb(a)
        val q = Oklch.fromArgb(b)
        return p.c >= GREY_CHROMA && q.c >= GREY_CHROMA && abs((p.h - q.h + 540) % 360 - 180) < MIN_HUE_GAP
    }

    /** Purple stays out of the suggestions (the No Purple rule); it can still be picked. */
    private val PURPLE = 285.0..335.0

    /** The hue line at [hue] degrees. */
    fun hue(hue: Double): Long = Oklch(HUE_LIGHTNESS, CHROMA, ((hue % 360) + 360) % 360).toArgb()

    /** [base]'s hue and chroma at lightness [l], kept within the range shades use. */
    fun shade(base: Long, l: Double): Long = Oklch.fromArgb(base).copy(l = l.coerceIn(Shades.MIN_L, Shades.MAX_L)).toArgb()

    /**
     * A starting suggestion for a new category: of the hues that clash with nothing in [taken], the one
     * farthest from all of it (or simply the farthest when every hue clashes with something).
     */
    fun freest(taken: List<Long>): Long {
        val candidates = (0 until 360 step 5).map { it.toDouble() }.filter { it !in PURPLE }.map(::hue)
        val free = candidates.filter { c -> taken.none { clashes(c, it, byHue = true) } }
        return free.ifEmpty { candidates }.maxBy { c -> taken.minOfOrNull { Oklch.distance(c, it) } ?: Double.MAX_VALUE }
    }
}

/**
 * Subcategory shades: the category colour stepped in OKLCH lightness with its hue held, so every
 * shade stays in the family. Chroma is reduced only as far as sRGB requires.
 */
object Shades {
    const val STEP = 0.06
    const val MIN_L = 0.32
    const val MAX_L = 0.93

    /** Shade [index] of [baseArgb]: one step lighter, one darker, two lighter, …, skipping steps outside the usable range. */
    fun of(baseArgb: Long, index: Int): Long {
        val base = Oklch.fromArgb(baseArgb)
        val steps = (1..6).flatMap { listOf(it, -it) }.filter { base.l + it * STEP in MIN_L..MAX_L }
        return base.copy(l = base.l + steps[index % steps.size] * STEP).toArgb()
    }
}
