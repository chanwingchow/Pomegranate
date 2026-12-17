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
import kotlin.math.min
import kotlin.math.roundToInt

// Generate once per shape. SVG scales the map with the control, including during a drag.
@Composable
internal fun GlassLenses() {
    if (AppGlobals.isExporting) return
    DisposableEffect(Unit) {
        val svg = document.createElementNS("http://www.w3.org/2000/svg", "svg")
        svg.setAttribute("width", "0")
        svg.setAttribute("height", "0")
        svg.setAttribute("style", "position:absolute")
        svg.setAttribute("aria-hidden", "true")
        svg.innerHTML = lens("bar", 242, 54, 18) + lens("thumb", 77, 44, 12) +
            lens("link", 125, 54, 20) + lens("menu", 350, 170, 30)
        document.body?.appendChild(svg)
        onDispose { svg.remove() }
    }
}

private fun lens(id: String, width: Int, height: Int, strength: Int): String {
    val canvas = document.createElement("canvas") as HTMLCanvasElement
    canvas.width = width
    canvas.height = height
    val context = canvas.getContext("2d") as? CanvasRenderingContext2D ?: return ""
    val image = context.createImageData(width.toDouble(), height.toDouble())
    val pixels = Uint8Array(image.data.buffer)
    val radius = min(height / 2.0, 27.0)
    // R/G sample towards the centre for mild magnification, then bend more at the rim.
    fun channel(pixel: Int, size: Int, normal: Double, bend: Double): Byte {
        val magnification = (pixel + .5 - size / 2.0) * .05
        val shift = magnification + normal * bend
        return (127.5 - 255 * shift / strength).roundToInt().coerceIn(0, 255).toByte()
    }
    fun normal(pixel: Int, size: Int): Double {
        val p = pixel + 0.5
        return p - p.coerceIn(radius, size - radius)
    }
    for (y in 0 until height) {
        val dy = normal(y, height)
        for (x in 0 until width) {
            val dx = normal(x, width)
            val distance = min(1.0, hypot(dx, dy) / radius)
            val bend = .14 * distance * distance
            val offset = 4 * (y * width + x)
            pixels[offset] = channel(x, width, dx, bend)
            pixels[offset + 1] = channel(y, height, dy, bend)
            pixels[offset + 3] = 255.toByte()
        }
    }
    context.putImageData(image, 0.0, 0.0)
    return """
        <filter id="lens-$id" color-interpolation-filters="sRGB" x="0" y="0" width="100%" height="100%">
          <feImage href="${canvas.toDataURL()}" width="100%" height="100%" preserveAspectRatio="none" result="map"/>
          <feDisplacementMap in="SourceGraphic" in2="map" scale="$strength" xChannelSelector="R" yChannelSelector="G"/>
        </filter>
    """.trimIndent()
}
