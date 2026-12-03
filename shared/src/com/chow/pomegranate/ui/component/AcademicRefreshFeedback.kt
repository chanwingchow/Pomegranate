package com.chow.pomegranate.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.chow.pomegranate.Res
import com.chow.pomegranate.refresh_failed
import kotlinx.coroutines.flow.Flow
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun AcademicRefreshFeedback(failures: Flow<Unit>) {
    val snackbar = LocalSnackbarHostState.current
    val message = stringResource(Res.string.refresh_failed)
    LaunchedEffect(failures, snackbar, message) {
        failures.collect { snackbar.showSnackbar(message) }
    }
}
