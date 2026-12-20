package com.sbhatla.fourkw.domain

/** Stable category ids are persisted; colors are shared by every surface (timeline, totals, chips). */
enum class Category(val id: String, val label: String, val argb: Long) {
    WORK("work", "Work / Study", 0xFF6B8F5E),
    EXERCISE("exercise", "Exercise", 0xFF2F8C84),
    SOCIAL("social", "Going out / Friends", 0xFF5677B0),
    TRAVEL("travel", "Vacation / Travel", 0xFF8467AE),
    CHORES("chores", "Chores / Errands", 0xFF9A7650),
    MEALS("meals", "Meals", 0xFFCC8550),
    RELAX("relax", "Relaxing", 0xFFC4A143),
    HOBBY("hobby", "Hobby", 0xFFB2607A),
    COMMUTE("commute", "Commute", 0xFF677685),
    SLEEP("sleep", "Sleep", 0xFF353B4A),
    PHONE("phone", "On phone", 0xFF7FA3C2),
    OTHER("other", "Other", 0xFFA08C80);

    companion object {
        const val UNKNOWN_ARGB: Long = 0xFFBDBDBD

        /** Categories a person can assign by hand; phone time is only ever observed. */
        val assignable: List<Category> = entries.filter { it != PHONE }

        fun fromId(id: String): Category = entries.firstOrNull { it.id == id } ?: OTHER
    }
}
