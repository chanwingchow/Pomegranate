package com.chow.pomegranate.ui.screen.account

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.edit_nickname
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.nickname
import com.chow.pomegranate.nickname_default_hint
import com.chow.pomegranate.nickname_hint
import com.chow.pomegranate.nickname_save_failed
import com.chow.pomegranate.repository.AccountNicknameRepository
import com.chow.pomegranate.save
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.annotation.KoinViewModel

@Serializable
data class AccountNicknameRoute(
    val userId: String,
    val isDemo: Boolean = false,
    val nickname: String = ""
) : NavKey

@KoinViewModel
class AccountNicknameViewModel(
    private val repository: AccountNicknameRepository,
    private val session: SessionManager
) : ViewModel() {
    fun save(route: AccountNicknameRoute, nickname: String, onResult: (Throwable?) -> Unit) {
        viewModelScope.launch {
            try {
                check(session.accounts.value.any { it.userId == route.userId && it.isDemo == route.isDemo }) { "账号已移除，请返回后重试。" }
                repository.save(route.userId, route.isDemo, nickname)
                onResult(null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                onResult(failure)
            }
        }
    }
}

@Composable
internal fun AccountNicknameSheet(
    route: AccountNicknameRoute,
    viewModel: AccountNicknameViewModel = koinViewModel()
) {
    val language = LocalAppLanguage.current
    val stack = LocalBackStack.current
    var name by rememberSaveable { mutableStateOf(route.nickname) }
    var saving by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                stringResource(Res.string.edit_nickname),
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                route.userId,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PomTextField(
                name,
                { if (it.length <= 24) name = it },
                Modifier.fillMaxWidth(),
                label = stringResource(Res.string.nickname),
                placeholder = stringResource(Res.string.nickname_hint),
                supportingText = stringResource(Res.string.nickname_default_hint, name.length),
                enabled = !saving
            )
            Button(
                onClick = {
                    saving = true
                    viewModel.save(route, name) { failure ->
                        saving = false
                        if (failure == null) stack.removeLastOrNull()
                        else scope.launch {
                            snackbar.showSnackbar(
                                failure.message ?: language.text(Res.string.nickname_save_failed)
                            )
                        }
                    }
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(Res.string.save)) }
        }
        AppSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}
