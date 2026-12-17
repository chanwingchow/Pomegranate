package com.chow.pomegranate.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.varabyte.kobweb.core.AppGlobals
import com.varabyte.kobweb.core.isExporting
import kotlinx.browser.document
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.set
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import kotlin.math.hypot
import kotlin.math.roundToInt

// Use a single small displacement map for the moving thumb.
@Composable
internal fun GlassLenses() {
    if (AppGlobals.isExporting) return
    DisposableEffect(Unit) {
        val svg = document.createElementNS("http://www.w3.org/2000/svg", "svg")
        svg.setAttribute("width", "0")
        svg.setAttribute("height", "0")
        svg.setAttribute("style", "position:absolute")
        svg.setAttribute("aria-hidden", "true")
        svg.innerHTML = thumbLens()
        document.body?.appendChild(svg)
        onDispose { svg.remove() }
    }
}

private fun thumbLens(): String {
    val width = 77
    val height = 44
    val canvas = document.createElement("canvas") as HTMLCanvasElement
    canvas.width = width
    canvas.height = height
    val context = canvas.getContext("2d") as? CanvasRenderingContext2D ?: return ""
    val image = context.createImageData(width.toDouble(), height.toDouble())
    val pixels = Uint8Array(image.data.buffer)
    val radius = height / 2.0
    // Neutral R/G at the centre. A scale of 3 limits each axis to 1.5 CSS pixels.
    fun channel(normal: Double, bend: Double): Byte =
        (127.5 - 127.5 * normal / radius * bend).roundToInt().coerceIn(0, 255).toByte()

    fun normal(pixel: Int, size: Int): Double {
        val p = pixel + 0.5
        return p - p.coerceIn(radius, size - radius)
    }
    for (y in 0 until height) {
        val dy = normal(y, height)
        for (x in 0 until width) {
            val dx = normal(x, width)
            val distance = ((hypot(dx, dy) - radius + 6.0) / 6.0).coerceIn(0.0, 1.0)
            val bend = distance * distance
            val offset = 4 * (y * width + x)
            pixels[offset] = channel(dx, bend)
            pixels[offset + 1] = channel(dy, bend)
            pixels[offset + 3] = 255.toByte()
        }
    }
    context.putImageData(image, 0.0, 0.0)
    return """
        <filter id="lens-thumb" color-interpolation-filters="sRGB" x="0" y="0" width="100%" height="100%">
          <feImage href="${canvas.toDataURL()}" width="100%" height="100%" preserveAspectRatio="none" result="map"/>
          <feDisplacementMap in="SourceGraphic" in2="map" scale="3" xChannelSelector="R" yChannelSelector="G"/>
        </filter>
    """.trimIndent()
}
