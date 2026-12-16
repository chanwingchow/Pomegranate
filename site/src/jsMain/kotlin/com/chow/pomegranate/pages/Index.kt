package com.chow.pomegranate.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.chow.pomegranate.components.sections.Downloads
import com.varabyte.kobweb.compose.dom.GenericTag
import com.varabyte.kobweb.core.Page
import com.varabyte.kobweb.navigation.BasePath
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Img
import org.jetbrains.compose.web.dom.Main
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement

@Page
@Composable
fun HomePage() {
    Main(attrs = {
        classes("hero")
        onMouseMove { event ->
            val surface = event.currentTarget as HTMLElement
            surface.style.setProperty("--light-x", "${event.clientX}px")
            surface.style.setProperty("--light-y", "${event.clientY}px")
        }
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
}

private enum class Screen(val file: String, val label: String) {
    Timetable("timetable", "课表"),
    Modules("modules", "模块"),
    Me("me", "我的"),
}

@Composable
private fun Preview() {
    var selected by remember { mutableStateOf(Screen.Timetable) }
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
        }) {
            Screen.entries.forEach { screen ->
                Button(attrs = {
                    attr("aria-pressed", (selected == screen).toString())
                    onClick { selected = screen }
                }) { Text(screen.label) }
            }
        }
    }
}

@Composable
private fun DevicePreview(device: String, label: String, selected: Screen) {
    val image = BasePath.prependTo("/assets/$device-${selected.file}")
    val description = "$label · ${selected.label}"
    val target = "$device-preview"
    Button(attrs = {
        classes(device)
        attr("popovertarget", target)
        attr("aria-label", "放大查看$description")
    }) {
        Screenshot(image, description)
    }
    Button(attrs = {
        id(target)
        classes("enlarged")
        attr("popover", "auto")
        attr("popovertarget", target)
        attr("popovertargetaction", "hide")
        attr("aria-label", "关闭大图")
    }) {
        Screenshot(image, description)
    }
}

@Composable
private fun Screenshot(path: String, description: String) {
    GenericTag<Element>("picture") {
        GenericTag<Element>("source", attrs = {
            attr("media", "(prefers-color-scheme: dark)")
            attr("srcset", "$path-dark.webp")
        })
        Img(src = "$path.webp", alt = description)
    }
}
