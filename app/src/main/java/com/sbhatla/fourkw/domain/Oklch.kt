package com.sbhatla.fourkw.domain

import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** A colour in OKLCH (Björn Ottosson's OKLab in polar form): perceptual lightness, chroma, hue in degrees. */
data class Oklch(val l: Double, val c: Double, val h: Double) {
    /** Opaque ARGB; chroma is lowered until the colour fits sRGB, keeping lightness and hue. */
    fun toArgb(): Long {
        var rgb = linearRgb(l, c, h)
        if (!rgb.inGamut()) {
            var lo = 0.0
            var hi = c
            repeat(24) {
                val mid = (lo + hi) / 2
                if (linearRgb(l, mid, h).inGamut()) lo = mid else hi = mid
            }
            rgb = linearRgb(l, lo, h)
        }
        val (r, g, b) = rgb.map { (encode(it).coerceIn(0.0, 1.0) * 255).roundToInt().toLong() }
        return 0xFF000000L or (r shl 16) or (g shl 8) or b
    }

    companion object {
        /** Euclidean distance in OKLab; about 0.02 is a just-noticeable difference. */
        fun distance(x: Long, y: Long): Double {
            val p = fromArgb(x)
            val q = fromArgb(y)
            val da = p.c * cos(Math.toRadians(p.h)) - q.c * cos(Math.toRadians(q.h))
            val db = p.c * sin(Math.toRadians(p.h)) - q.c * sin(Math.toRadians(q.h))
            return hypot(p.l - q.l, hypot(da, db))
        }

        fun fromArgb(argb: Long): Oklch {
            val r = decode(((argb shr 16) and 0xFF) / 255.0)
            val g = decode(((argb shr 8) and 0xFF) / 255.0)
            val b = decode((argb and 0xFF) / 255.0)
            val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
            val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
            val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
            val okL = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
            val okA = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
            val okB = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
            return Oklch(okL, hypot(okA, okB), (Math.toDegrees(atan2(okB, okA)) + 360) % 360)
        }

        private fun linearRgb(l: Double, c: Double, h: Double): List<Double> {
            val a = c * cos(Math.toRadians(h))
            val b = c * sin(Math.toRadians(h))
            val l3 = (l + 0.3963377774 * a + 0.2158037573 * b).pow(3)
            val m3 = (l - 0.1055613458 * a - 0.0638541728 * b).pow(3)
            val s3 = (l - 0.0894841775 * a - 1.2914855480 * b).pow(3)
            return listOf(
                4.0767416621 * l3 - 3.3077115913 * m3 + 0.2309699292 * s3,
                -1.2684380046 * l3 + 2.6097574011 * m3 - 0.3413193965 * s3,
                -0.0041960863 * l3 - 0.7034186147 * m3 + 1.7076147010 * s3,
            )
        }

        private fun List<Double>.inGamut() = all { it in -1e-4..1 + 1e-4 }

        private fun decode(c: Double) = if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

        private fun encode(c: Double) = if (c <= 0.0031308) 12.92 * c else 1.055 * c.coerceAtLeast(0.0).pow(1 / 2.4) - 0.055
    }
}
