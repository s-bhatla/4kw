package com.sbhatla.fourkw.domain

/** Built-in categories as the default catalog resolves them; equality is by id, so these match any catalog. */
internal object Cat {
    private fun of(id: String) = Catalog.DEFAULT.category(id)
    val WORK = of(Builtin.WORK)
    val SOCIAL = of(Builtin.SOCIAL)
    val HEALTH = of(Builtin.HEALTH)
    val ERRANDS = of(Builtin.ERRANDS)
    val HOBBY = of(Builtin.HOBBY)
    val MEALS = of(Builtin.MEALS)
    val SLEEP = of(Builtin.SLEEP)
    val SCREEN = of(Builtin.SCREEN)
    val OTHER = of(Builtin.OTHER)
}

internal object Sub {
    private fun of(id: String) = Catalog.DEFAULT.subcategory(id)!!
    val GYM = of(Builtin.GYM)
    val FRIENDS = of(Builtin.FRIENDS)
    val YOUTUBE = of(Builtin.YOUTUBE)
}
