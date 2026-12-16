package com.chow.pomegranate.components.sections

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.chow.pomegranate.downloads.Device
import com.chow.pomegranate.downloads.LATEST_RELEASE_URL
import com.chow.pomegranate.downloads.PROJECT_URL
import com.chow.pomegranate.downloads.PackageType
import com.chow.pomegranate.downloads.Platform
import com.chow.pomegranate.downloads.Release
import com.chow.pomegranate.downloads.ReleasePackage
import com.chow.pomegranate.downloads.detectDevice
import com.chow.pomegranate.downloads.fetchBundledRelease
import com.chow.pomegranate.downloads.fetchLatestRelease
import com.chow.pomegranate.downloads.recommendedPackage
import com.varabyte.kobweb.core.AppGlobals
import com.varabyte.kobweb.core.isExporting
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Section
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.w3c.dom.events.Event

@Composable
internal fun Downloads() {
    var device by remember { mutableStateOf(Device(null)) }
    var release by remember { mutableStateOf<Release?>(null) }
    var loading by remember { mutableStateOf(true) }
    if (!AppGlobals.isExporting) {
        LaunchedEffect(Unit) {
            launch {
                val bundled = fetchBundledRelease()
                if (release == null) release = bundled
            }
            launch {
                fetchLatestRelease()?.let { release = it }
                loading = false
            }
            device = detectDevice()
        }
    }

    val packages = release?.packages.orEmpty()
    val recommended = device.recommendedPackage(packages)
    Section(attrs = {
        classes("downloads")
        attr("aria-label", "下载小石榴")
    }) {
        Div(attrs = { classes("download-split") }) {
            A(href = recommended?.url ?: LATEST_RELEASE_URL, attrs = {
                classes("download-primary")
                if (recommended != null) attr("title", recommended.type.label)
            }) {
                Text(
                    when (recommended?.type?.platform) {
                        Platform.ANDROID -> "下载 APK"
                        null -> "查看发布页"
                        else -> "下载 ${recommended.type.platform.label} 版"
                    }
                )
            }
            Button(attrs = {
                classes("download-options")
                attr("popovertarget", "versions")
                attr("aria-label", "其他版本")
                attr("title", "其他版本")
            })
        }
        A(href = PROJECT_URL, attrs = {
            classes("source-link")
            attr("target", "_blank")
            attr("rel", "noopener noreferrer")
        }) {
            Text("GitHub")
        }
        P(attrs = { classes("download-context") }) {
            release?.let { current ->
                A(href = "$PROJECT_URL/releases/tag/${current.version}", attrs = {
                    classes("release-version")
                }) { Text(current.version) }
            }
            Text(
                when {
                    device.platform == Platform.IOS -> "iPhone 和 iPad 暂无安装包"
                    recommended != null -> recommended.type.compatibility
                    release != null -> "点击箭头选择安装包"
                    loading -> "正在获取版本信息…"
                    else -> "请在发布页查看安装包"
                }
            )
        }
        VersionList(packages.filter { it != recommended })
    }
}

@Composable
private fun VersionList(packages: List<ReleasePackage>) {
    Div(attrs = {
        classes("versions-panel")
        id("versions")
        attr("popover", "auto")
        attr("aria-label", "可用版本")
        ref { panel ->
            // The browser can flip the menu above its anchor on short screens.
            val align: (Event) -> Unit = {
                val trigger = panel.parentElement?.querySelector(".download-options")
                if (trigger != null && panel.matches(":popover-open")) {
                    val button = trigger.getBoundingClientRect()
                    val menu = panel.getBoundingClientRect()
                    val x = button.left + button.width / 2 - panel.offsetLeft
                    val edge = if (menu.bottom <= button.bottom) "bottom" else "top"
                    panel.style.setProperty("--menu-origin", "${x}px $edge")
                }
            }
            panel.addEventListener("toggle", align)
            onDispose { panel.removeEventListener("toggle", align) }
        }
    }) {
        if (packages.isEmpty()) {
            P(attrs = { classes("versions-note") }) {
                A(href = LATEST_RELEASE_URL) { Text("在发布页查看安装包") }
            }
            return@Div
        }

        val byPlatform = packages.groupBy { it.type.platform }
        val platforms = byPlatform.keys.filter { it != Platform.IOS }
        if (platforms.isNotEmpty()) {
            Div(attrs = { classes("platforms") }) {
                platforms.forEach { platform ->
                    Div(attrs = { classes("platform") }) {
                        H2 {
                            Span(attrs = {
                                classes("platform-icon", "icon-${platform.name.lowercase()}")
                                attr("aria-hidden", "true")
                            })
                            Text(platform.label)
                        }
                        byPlatform.getValue(platform).forEach { release ->
                            A(href = release.url, attrs = {
                                classes("release-link")
                                attr("title", release.type.label)
                            }) {
                                Text(
                                    when (release.type) {
                                        PackageType.WINDOWS_MSI -> "x64 安装版"
                                        PackageType.WINDOWS_PORTABLE -> "x64 免安装版"
                                        else -> release.type.label
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        byPlatform[Platform.IOS]?.firstOrNull()?.let { simulator ->
            P(attrs = { classes("versions-note") }) {
                Text("iOS 仅提供模拟器包。 ")
                A(href = simulator.url) { Text(simulator.type.label) }
            }
        }
    }
}
