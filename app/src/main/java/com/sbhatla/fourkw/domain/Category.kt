package com.sbhatla.fourkw.domain

/**
 * Stable category ids are persisted. Colours are tuned for the black-grey ground and are the only
 * colour in the app besides the red reserved for unaccounted time; each one is identical everywhere.
 */
enum class Category(val id: String, val label: String, val shortLabel: String, val argb: Long) {
    WORK("work", "Work", "Work", 0xFF4C8DF6),
    SOCIAL("social", "Social", "Social", 0xFFFF8A3D),
    HEALTH("health", "Health", "Health", 0xFF3DD68C),
    VACATION("vacation", "Vacation", "Vacation", 0xFF2EC4C9),
    ERRANDS("errands", "Errands", "Errands", 0xFFAF8B5E),
    LEARNING("learning", "Learning", "Learning", 0xFF55C6F4),
    HOBBY("hobby", "Hobbies", "Hobbies", 0xFFFF6FA8),
    MEALS("meals", "Meals", "Meals", 0xFFF2C94C),
    RELAX("relax", "Relaxing", "Relax", 0xFFA3E048),
    SLEEP("sleep", "Sleep", "Sleep", 0xFF34405A),
    SCREEN("screen", "Screen time", "Screen", 0xFF8C9BAB),
    OTHER("other", "Other", "Other", 0xFF807973);

    /** In declaration order; the order also fixes each subcategory's shade. */
    val subcategories: List<Subcategory> by lazy { Subcategory.entries.filter { it.category == this } }

    companion object {
        /** Observed but unexplained time: drawn as minute dashes, never filled. */
        const val UNKNOWN_ARGB: Long = 0xFF4A4C53

        fun fromId(id: String): Category = entries.firstOrNull { it.id == id } ?: OTHER
    }
}

/**
 * An optional refinement of a [Category]. Ids are persisted and unique across all categories.
 * Each one is drawn in its own shade of the category colour, so a day still reads by category first.
 * Time in front of one of [packages] is filed under the subcategory automatically.
 */
enum class Subcategory(val id: String, val category: Category, val label: String, val packages: Set<String> = emptySet()) {
    WORKING("working", Category.WORK, "Working"),
    OFFICE("office", Category.WORK, "Office"),
    COMMUTE("commute", Category.WORK, "Commute"),

    GOING_OUT("going-out", Category.SOCIAL, "Going out"),
    FRIENDS("friends", Category.SOCIAL, "Friends"),
    FAMILY("family", Category.SOCIAL, "Family"),

    GYM("gym", Category.HEALTH, "Gym"),
    WALK("walk", Category.HEALTH, "Walk"),
    RUNNING("running", Category.HEALTH, "Running"),
    EXERCISE("exercise", Category.HEALTH, "Exercise"),

    PAPERWORK("paperwork", Category.ERRANDS, "Paperwork"),
    GROCERIES("groceries", Category.ERRANDS, "Groceries"),
    SHOPPING("shopping", Category.ERRANDS, "Shopping"),
    CHORES("chores", Category.ERRANDS, "Chores"),

    YOUTUBE("youtube", Category.SCREEN, "YouTube", setOf("com.google.android.youtube")),
    INSTAGRAM("instagram", Category.SCREEN, "Instagram", setOf("com.instagram.android", "com.instagram.lite"));

    val argb: Long by lazy { Shades.of(category.argb, category.subcategories.indexOf(this)) }

    companion object {
        fun fromId(id: String?): Subcategory? = id?.let { entries.firstOrNull { s -> s.id == it } }

        fun forPackage(packageName: String): Subcategory? = entries.firstOrNull { packageName in it.packages }
    }
}

/**
 * Subcategory shades: the category colour stepped in OKLCH lightness with its hue held, so every
 * shade stays in the family. Chroma is reduced only as far as sRGB requires.
 */
object Shades {
    const val STEP = 0.06
    private const val MIN_L = 0.32
    private const val MAX_L = 0.93

    /** Shade [index] of [baseArgb]: one step lighter, one darker, two lighter, …, skipping steps outside the usable range. */
    fun of(baseArgb: Long, index: Int): Long {
        val base = Oklch.fromArgb(baseArgb)
        val steps = (1..6).flatMap { listOf(it, -it) }.filter { base.l + it * STEP in MIN_L..MAX_L }
        return base.copy(l = base.l + steps[index] * STEP).toArgb()
    }
}
