package com.chow.pomegranate

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    var appTitle by remember { mutableStateOf("") }
    Window(onCloseRequest = ::exitApplication, title = appTitle) {
        App(onTitleResolved = { appTitle = it })
    }
}
