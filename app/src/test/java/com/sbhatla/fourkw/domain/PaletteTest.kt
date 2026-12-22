package com.sbhatla.fourkw.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PaletteTest {
    private val catalog = Catalog.DEFAULT
    private val subcategories = catalog.categories.flatMap(catalog::subcategoriesOf)

    private data class Swatch(val name: String, val argb: Long)

    private val swatches = catalog.categories.map { Swatch(it.label, it.argb) } +
        subcategories.map { Swatch("${it.category.label}/${it.label}", it.argb) }

    @Test
    fun `colours survive the trip through OKLCH`() {
        catalog.categories.forEach { assertEquals(it.label, it.argb, Oklch.fromArgb(it.argb).toArgb()) }
    }

    @Test
    fun `each default subcategory is a shade of its own category's hue`() {
        subcategories.forEach { sub ->
            val base = Oklch.fromArgb(sub.category.argb)
            val shade = Oklch.fromArgb(sub.argb)
            val hueDrift = abs((shade.h - base.h + 540) % 360 - 180)
            assertTrue("${sub.label} drifts ${"%.1f".format(hueDrift)}° from ${sub.category.label}", hueDrift <= 3.0)
            assertTrue("${sub.label} is no lighter or darker than ${sub.category.label}", abs(shade.l - base.l) >= Shades.STEP / 2)
        }
    }

    @Test
    fun `every default category and subcategory colour can be told apart`() {
        swatches.forEachIndexed { i, a ->
            swatches.drop(i + 1).forEach { b ->
                val d = Oklch.distance(a.argb, b.argb)
                assertTrue("${a.name} and ${b.name} are too close (${"%.3f".format(d)})", d >= Palette.MIN_DISTANCE)
            }
        }
    }

    @Test
    fun `the suggested colour for something new keeps clear of every colour in use`() {
        val suggestion = Palette.freest(swatches.map { it.argb })
        swatches.forEach { assertTrue(it.name, Oklch.distance(suggestion, it.argb) >= Palette.MIN_DISTANCE) }
    }

    @Test
    fun `an owner's colour replaces the shade, and new subcategories take the next shade`() {
        val custom = Catalog(
            Builtin.CATEGORIES + CategoryRow("c-1", "Reading", 0xFF55AA66, 12),
            Builtin.SUBCATEGORIES +
                SubcategoryRow("c-2", Builtin.HEALTH, "Yoga", 0xFF123456, 4) +
                SubcategoryRow("c-3", Builtin.HEALTH, "Swim", null, 5) +
                SubcategoryRow("c-4", "c-1", "Novels", null, 0),
        )
        val health = custom.category(Builtin.HEALTH)
        assertEquals(listOf("Gym", "Walk", "Running", "Exercise", "Yoga", "Swim"), custom.subcategoriesOf(health).map { it.label })
        assertEquals(0xFF123456, custom.subcategory("c-2")!!.argb)
        assertEquals(Shades.of(health.argb, 5), custom.subcategory("c-3")!!.argb)
        assertNull(custom.subcategory("c-3")!!.customArgb)
        assertEquals(Shades.of(0xFF55AA66, 0), custom.subcategory("c-4")!!.argb)
        assertEquals("Reading", custom.categories.last().label)
    }

    @Test
    fun `an id nothing knows reads as Other, and subcategory ids are unique`() {
        assertEquals(Builtin.OTHER, catalog.category("gone").id)
        assertEquals(subcategories.size, subcategories.map { it.id }.toSet().size)
    }
}
