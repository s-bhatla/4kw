package com.sbhatla.fourkw.data

import com.sbhatla.fourkw.domain.Builtin
import com.sbhatla.fourkw.domain.Catalog

/** Built-in categories as the default catalog resolves them; equality is by id, so these match the seeded database. */
internal object Cat {
    private fun of(id: String) = Catalog.DEFAULT.category(id)
    val WORK = of(Builtin.WORK)
    val HEALTH = of(Builtin.HEALTH)
    val ERRANDS = of(Builtin.ERRANDS)
    val HOBBY = of(Builtin.HOBBY)
    val SOCIAL = of(Builtin.SOCIAL)
    val SCREEN = of(Builtin.SCREEN)
    val SLEEP = of(Builtin.SLEEP)
    val OTHER = of(Builtin.OTHER)
}

internal object Sub {
    private fun of(id: String) = Catalog.DEFAULT.subcategory(id)!!
    val GYM = of(Builtin.GYM)
    val FRIENDS = of(Builtin.FRIENDS)
    val GROCERIES = of("groceries")
    val YOUTUBE = of(Builtin.YOUTUBE)
}
