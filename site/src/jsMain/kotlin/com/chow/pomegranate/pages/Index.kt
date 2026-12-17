package com.chow.pomegranate.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.chow.pomegranate.components.sections.Downloads
import com.varabyte.kobweb.compose.dom.GenericTag
import com.varabyte.kobweb.core.Page
import com.varabyte.kobweb.navigation.BasePath
import kotlinx.browser.document
import kotlinx.browser.window
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Img
import org.jetbrains.compose.web.dom.Main
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import org.w3c.dom.pointerevents.PointerEvent
import kotlin.js.json
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

@Page
@Composable
fun HomePage() {
    Main(attrs = {
        classes("hero")
    }) {
        Div(attrs = { classes("hero-copy") }) {
            Div(attrs = { classes("logo") }) {
                Img(src = BasePath.prependTo("/assets/logo.png"), alt = "")
            }
            H1 { Text("小石榴") }
            P(attrs = { classes("subtitle") }) { Text("广财非官方教务客户端") }
            P(attrs = { classes("intro") }) { Text("查课表、看成绩、读通知，手机电脑都能用。") }
            Downloads()
        }
        Preview()
    }
    AnimateLayoutChange()
    GlassLenses()
    DisposableEffect(Unit) {
        val lights = listOf(
            ".source-link", ".versions-panel", ".download-primary", ".download-options",
        ).mapNotNull {
            (document.querySelector(it) as? HTMLElement)?.trackLight()
        }
        onDispose { lights.forEach { it() } }
    }
}

// Local coordinates keep the highlight aligned even when the page scrolls.
private fun HTMLElement.trackLight(): () -> Unit {
    val handle: (Event) -> Unit = handle@{ event ->
        val input = event as PointerEvent
        if (!input.isPrimary) return@handle
        when (event.type) {
            "pointerdown", "pointermove" -> {
                val bounds = getBoundingClientRect()
                val x = (input.clientX - bounds.left) / bounds.width
                val y = (input.clientY - bounds.top) / bounds.height
                style.setProperty("--light-x", "${x * 100}%")
                style.setProperty("--light-y", "${y * 100}%")
                if (id == "versions") style.setProperty("--reflection", "${atan2(x - .5, .5 - y)}rad")
                if (!hasAttribute("data-lit")) setAttribute("data-lit", "")
            }
            "pointerup" -> if (input.pointerType != "mouse") removeAttribute("data-lit")
            else -> removeAttribute("data-lit")
        }
    }
    val events = listOf("pointerdown", "pointermove", "pointerup", "pointerleave", "pointercancel")
    events.forEach { addEventListener(it, handle) }
    return { events.forEach { removeEventListener(it, handle) } }
}

private data class Placement(val x: Int, val y: Int, val width: Int)

@Composable
private fun AnimateLayoutChange() {
    DisposableEffect(Unit) {
        val items = listOf(".logo", "h1", ".subtitle", ".intro", ".downloads", ".preview")
            .mapNotNull { document.querySelector(".hero $it") as? HTMLElement }
        val reducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)")
        val compact = window.matchMedia("(max-width: 55rem)")
        var stacked = compact.matches
        // Offsets exclude transforms, including a transition still in progress.
        fun placements() = items.map { Placement(it.offsetLeft, it.offsetTop, it.offsetWidth) }
        var previous = placements()
        val resize: (Event) -> Unit = {
            val next = placements()
            if (stacked != compact.matches && !reducedMotion.matches) {
                items.forEachIndexed { index, item ->
                    val from = previous[index]
                    val to = next[index]
                    // Trace the same curve backwards on expansion. The vertical gap opens
                    // before the preview moves across the download controls.
                    val frames = Array(21) { step ->
                        val t = step / 20.0
                        val remaining = 1 - t
                        val early = remaining * remaining * remaining
                        val late = 1 - t * t * t
                        val horizontal = if (stacked) early else late
                        val vertical = if (stacked) late else early
                        val dx = (from.x - to.x) * horizontal
                        val dy = (from.y - to.y) * vertical
                        val scale = 1 + (from.width - to.width) * horizontal / to.width.coerceAtLeast(1)
                        json("transform" to "translate(${dx}px, ${dy}px) scale($scale)")
                    }
                    item.asDynamic().animate(
                        frames,
                        json("duration" to 460, "easing" to "cubic-bezier(.26, 0, .22, 1)"),
                    )
                }
            }
            stacked = compact.matches
            previous = next
        }
        window.addEventListener("resize", resize)
        onDispose { window.removeEventListener("resize", resize) }
    }
}

private enum class Screen(val file: String, val label: String) {
    Modules("modules", "模块"),
    Timetable("timetable", "课表"),
    Me("me", "我的"),
}

@Composable
private fun Preview() {
    var selected by remember { mutableStateOf(Screen.Timetable) }
    fun select(screen: Screen) { selected = screen }

    GenericTag<Element>("figure", attrs = {
        classes("preview")
        attr("aria-label", "小石榴界面预览，使用演示数据")
    }) {
        Div(attrs = { classes("devices") }) {
            Div(attrs = { classes("bubble", "bubble-large") })
            Div(attrs = { classes("bubble", "bubble-small") })
            DevicePreview("desktop", "桌面端", selected)
            DevicePreview("phone", "手机端", selected)
        }
        Div(attrs = {
            classes("switcher")
            attr("role", "group")
            attr("aria-label", "切换预览")
            ref { bar ->
                val remove = bar.trackSelection({ selected }, ::select)
                onDispose { remove() }
            }
        }) {
            Screen.entries.forEach { screen ->
                Button(attrs = {
                    attr("aria-pressed", (selected == screen).toString())
                    onClick { select(screen) }
                }) { Text(screen.label) }
            }
            Div(attrs = {
                classes("switcher-highlight")
                attr("aria-hidden", "true")
            }) {
                Screen.entries.forEach { screen -> Div { Text(screen.label) } }
            }
        }
    }
}

// Let native button clicks handle taps and keyboard activation. Only capture a
// pointer once a horizontal drag is clear, leaving vertical scrolling to the browser.
private fun HTMLElement.trackSelection(current: () -> Screen, select: (Screen) -> Unit): () -> Unit {
    var pointer: Int? = null
    var startX = 0
    var startY = 0
    var original = Screen.Timetable
    var dragging = false
    var firstCenter = 0.0
    var step = 0.0
    val handle: (Event) -> Unit = handle@{ event ->
        val input = event as PointerEvent
        if (event.type == "pointerdown") {
            if (!input.isPrimary || input.button.toInt() != 0) return@handle
            val first = firstElementChild?.getBoundingClientRect() ?: return@handle
            pointer = input.pointerId
            original = current()
            startX = input.clientX
            startY = input.clientY
            firstCenter = first.left + first.width / 2
            step = first.width
            return@handle
        }
        if (input.pointerId != pointer) return@handle
        if (event.type == "pointermove") {
            if (!dragging) {
                val dx = abs(input.clientX - startX)
                if (dx < 5 || dx < abs(input.clientY - startY)) return@handle
                setPointerCapture(input.pointerId)
                dragging = true
                setAttribute("data-dragging", "")
            }
            val offset = (input.clientX - firstCenter).coerceIn(0.0, step * Screen.entries.lastIndex)
            style.setProperty("--drag-x", "${offset}px")
            val target = Screen.entries[(offset / step).roundToInt()]
            if (target != current()) select(target)
        } else {
            // Touch transfers implicit capture from the button to the bar.
            if (event.type == "lostpointercapture" && event.target != this) return@handle
            if (dragging && event.type != "pointerup") select(original)
            pointer = null
            dragging = false
            removeAttribute("data-dragging")
            style.removeProperty("--drag-x")
        }
    }
    val events = listOf("pointerdown", "pointermove", "pointerup", "pointercancel", "lostpointercapture")
    events.forEach { addEventListener(it, handle) }
    return { events.forEach { removeEventListener(it, handle) } }
}

@Composable
private fun DevicePreview(device: String, label: String, selected: Screen) {
    fun image(screen: Screen) = BasePath.prependTo("/assets/$device-${screen.file}")
    val description = "$label · ${selected.label}"
    val target = "$device-preview"
    Button(attrs = {
        classes(device)
        attr("popovertarget", target)
        attr("aria-label", "放大查看$description")
        onClick { event ->
            val bounds = (event.currentTarget as HTMLElement).getBoundingClientRect()
            val overlay = document.getElementById(target) as HTMLElement
            overlay.style.setProperty("--from-x", "${bounds.left + bounds.width / 2 - window.innerWidth / 2}px")
            overlay.style.setProperty("--from-y", "${bounds.top + bounds.height / 2 - window.innerHeight / 2}px")
        }
    }) {
        // Stable layers let CSS reverse an in-flight transition on the next click.
        Screen.entries.forEach { screen ->
            val position = when {
                screen < selected -> "left"
                screen > selected -> "right"
                else -> "current"
            }
            Screenshot(image(screen), "", position)
        }
    }
    Button(attrs = {
        id(target)
        classes("enlarged")
        attr("popover", "auto")
        attr("popovertarget", target)
        attr("popovertargetaction", "hide")
        attr("aria-label", "关闭大图")
    }) {
        Screenshot(image(selected), description)
    }
}

@Composable
private fun Screenshot(path: String, description: String, position: String? = null) {
    GenericTag<Element>("picture", attrs = {
        if (position != null) attr("data-position", position)
    }) {
        GenericTag<Element>("source", attrs = {
            attr("media", "(prefers-color-scheme: dark)")
            attr("srcset", "$path-dark.webp")
        })
        Img(src = "$path.webp", alt = description)
    }
}
