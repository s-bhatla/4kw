package com.sbhatla.fourkw.domain

/**
 * Stable category ids are persisted. Colours are tuned for the black-grey ground and are the only
 * colour in the app besides the red reserved for unaccounted time; each one is identical everywhere.
 */
enum class Category(val id: String, val label: String, val shortLabel: String, val argb: Long) {
    WORK("work", "Work / Study", "Work", 0xFF4C8DF6),
    EXERCISE("exercise", "Exercise", "Exercise", 0xFF3DD68C),
    SOCIAL("social", "Going out / Friends", "Out", 0xFFFF8A3D),
    TRAVEL("travel", "Vacation / Travel", "Travel", 0xFF2EC4C9),
    CHORES("chores", "Chores / Errands", "Chores", 0xFFC9A227),
    MEALS("meals", "Meals", "Meals", 0xFFF2C94C),
    RELAX("relax", "Relaxing", "Relax", 0xFFA3E048),
    HOBBY("hobby", "Hobby", "Hobby", 0xFFFF6FA8),
    COMMUTE("commute", "Commute", "Commute", 0xFF8C9BAB),
    SLEEP("sleep", "Sleep", "Sleep", 0xFF34405A),
    PHONE("phone", "On phone", "Phone", 0xFF5E6672),
    OTHER("other", "Other", "Other", 0xFFA08C80);

    companion object {
        /** Observed but unexplained time: drawn as minute dashes, never filled. */
        const val UNKNOWN_ARGB: Long = 0xFF4A4C53

        /** Categories a person can assign by hand; phone time is only ever observed. */
        val assignable: List<Category> = entries.filter { it != PHONE }

        fun fromId(id: String): Category = entries.firstOrNull { it.id == id } ?: OTHER
    }
}
