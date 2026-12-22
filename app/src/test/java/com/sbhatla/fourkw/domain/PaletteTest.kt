package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class PaletteTest {
    /** Euclidean distance in OKLab; about 0.02 is a just-noticeable difference. */
    private fun distance(x: Long, y: Long): Double {
        val p = Oklch.fromArgb(x)
        val q = Oklch.fromArgb(y)
        val da = p.c * cos(Math.toRadians(p.h)) - q.c * cos(Math.toRadians(q.h))
        val db = p.c * sin(Math.toRadians(p.h)) - q.c * sin(Math.toRadians(q.h))
        return sqrt((p.l - q.l) * (p.l - q.l) + da * da + db * db)
    }

    private data class Swatch(val name: String, val category: Category, val argb: Long)

    private val swatches = Category.entries.map { Swatch(it.label, it, it.argb) } +
        Subcategory.entries.map { Swatch("${it.category.label}/${it.label}", it.category, it.argb) }

    @Test
    fun `colours survive the trip through OKLCH`() {
        Category.entries.forEach { assertEquals(it.label, it.argb, Oklch.fromArgb(it.argb).toArgb()) }
    }

    @Test
    fun `each subcategory is a shade of its own category's hue`() {
        Subcategory.entries.forEach { sub ->
            val base = Oklch.fromArgb(sub.category.argb)
            val shade = Oklch.fromArgb(sub.argb)
            val hueDrift = abs((shade.h - base.h + 540) % 360 - 180)
            assertTrue("${sub.label} drifts ${"%.1f".format(hueDrift)}° from ${sub.category.label}", hueDrift <= 3.0)
            assertTrue("${sub.label} is no lighter or darker than ${sub.category.label}", abs(shade.l - base.l) >= Shades.STEP / 2)
        }
    }

    @Test
    fun `every category and subcategory colour can be told apart`() {
        swatches.forEachIndexed { i, a ->
            swatches.drop(i + 1).forEach { b ->
                val d = distance(a.argb, b.argb)
                assertTrue("${a.name} and ${b.name} are too close (${"%.3f".format(d)})", d >= 0.05)
            }
        }
    }

    @Test
    fun `subcategory ids are unique, since they are stored without their category`() {
        assertEquals(Subcategory.entries.size, Subcategory.entries.map { it.id }.toSet().size)
        Subcategory.entries.forEach { assertEquals(it, Subcategory.fromId(it.id)) }
    }
}
