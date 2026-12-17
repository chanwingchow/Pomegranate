package com.chow.pomegranate.ui.screen.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Domain
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.twotone.AutoMode
import androidx.compose.material.icons.twotone.DarkMode
import androidx.compose.material.icons.twotone.LightMode
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.LocalResultEventBus
import androidx.navigation3.runtime.result.ResultEffect
import com.chow.pomegranate.BuildConfig
import com.chow.pomegranate.Res
import com.chow.pomegranate.app_language
import com.chow.pomegranate.app_name
import com.chow.pomegranate.apply
import com.chow.pomegranate.auto
import com.chow.pomegranate.check_for_updates
import com.chow.pomegranate.connection_method
import com.chow.pomegranate.dark
import com.chow.pomegranate.demo_mode
import com.chow.pomegranate.dev_by_chow
import com.chow.pomegranate.downloading
import com.chow.pomegranate.i18n.AppLanguage
import com.chow.pomegranate.i18n.AppLanguageSettings
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.ic_logo
import com.chow.pomegranate.language_save_failed
import com.chow.pomegranate.light
import com.chow.pomegranate.logo
import com.chow.pomegranate.name_replacements
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.next_week
import com.chow.pomegranate.previous_week
import com.chow.pomegranate.ready_to_install
import com.chow.pomegranate.repository.AcademicWeekSelection
import com.chow.pomegranate.reset_to_automatic_week
import com.chow.pomegranate.resume_download
import com.chow.pomegranate.service.update.PROJECT_URL
import com.chow.pomegranate.service.update.UpdateInstaller
import com.chow.pomegranate.set_current_week
import com.chow.pomegranate.save_failed
import com.chow.pomegranate.settings
import com.chow.pomegranate.theme_mode
import com.chow.pomegranate.ui.component.AnimatedLazyColumn
import com.chow.pomegranate.ui.component.BackIconButton
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.PomSettingRow
import com.chow.pomegranate.ui.component.PomTopAppBar
import com.chow.pomegranate.ui.component.rememberCurrentDate
import com.chow.pomegranate.ui.navigation.AlertDialogSceneStrategy
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.ConnectionSettingsRoute
import com.chow.pomegranate.ui.screen.login.connectionPolicyLabel
import com.chow.pomegranate.ui.theme.PomegranateExpressiveTheme
import com.chow.pomegranate.ui.theme.ThemeMode
import com.chow.pomegranate.update_available
import com.chow.pomegranate.update_startup_prompt
import com.chow.pomegranate.version_history
import com.chow.pomegranate.week
import com.chow.pomegranate.week_number
import com.chow.pomegranate.week_tooltip
import com.chow.pomegranate.week_twenty
import com.chow.pomegranate.week_zero
import com.skydoves.cloudy.cloudy
import com.skydoves.cloudy.rememberSky
import com.skydoves.cloudy.sky
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * 设置页导航入口。
 */
internal fun EntryProviderScope<NavKey>.settingsEntry(updateInstaller: UpdateInstaller?) {
    entry<SettingsRoute> { SettingsScreen() }
    entry<AppUpdateRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
        AppUpdateSheet(
            it,
            updateInstaller
        )
    }
    entry<VersionHistoryRoute> { VersionHistoryScreen(updateInstaller?.target) }
    entry<VersionDetailsRoute> { VersionDetailsScreen(it.tag, updateInstaller?.target) }
    entry<WeekSettingRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) { WeekSettingSheet(it) }
    entry<ClassroomRulesRoute> { ClassroomRulesScreen() }
    entry<ClassroomRuleEditorRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
        ClassroomRuleEditorSheet(
            it
        )
    }
    entry<ClassroomBuiltinRulesRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
        ClassroomBuiltinRulesSheet(
            it
        )
    }
    entry<ClassroomRuleDeleteRoute>(metadata = AlertDialogSceneStrategy.alertDialog()) {
        ClassroomRuleDeleteDialog(
            it
        )
    }
}

/**
 * 设置页路由。
 */
@Serializable
data object SettingsRoute : NavKey

@Serializable
data class WeekSettingRoute(
    val week: Int,
    val manual: Boolean = false,
    val date: LocalDate? = null
) : NavKey

private data class WeekSelection(val week: Int?, val date: LocalDate?)

/**
 * 设置页。
 */
@Composable
private fun SettingsScreen(
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val updates = LocalAppUpdateViewModel.current
    val latest = updates?.latest?.collectAsState()?.value
    val updateState = updates?.state?.collectAsState()?.value
    val backStack = LocalBackStack.current
    SettingsContent(
        viewModel = viewModel,
        onUpdate = if (updates != null) {
            { if (backStack.lastOrNull() !is AppUpdateRoute) backStack.add(AppUpdateRoute()) }
        } else null,
        updateLabel = when (updateState) {
            is AppUpdateState.Downloading -> stringResource(Res.string.downloading)
            is AppUpdateState.Paused -> stringResource(Res.string.resume_download)
            is AppUpdateState.Ready -> stringResource(Res.string.ready_to_install)
            is AppUpdateState.Available -> stringResource(Res.string.update_available)
            null -> if (latest != null) stringResource(Res.string.update_available) else stringResource(
                Res.string.check_for_updates
            )
        },
        startupPromptsEnabled = updates?.startupPromptsEnabled?.collectAsState()?.value ?: true,
        startupPromptsError = updates?.startupPromptsError?.collectAsState()?.value?.let {
            stringResource(
                it
            )
        },
        onStartupPromptsChange = updates?.let { it::setStartupPromptsEnabled },
    )
}

@Preview
@Composable
private fun SettingsContentPreview() {
    PomegranateExpressiveTheme {
        SettingsContent()
    }
}


/**
 * 设置页内容。
 */
@Composable
private fun SettingsContent(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel? = null,
    onUpdate: (() -> Unit)? = null,
    updateLabel: String = stringResource(Res.string.check_for_updates),
    startupPromptsEnabled: Boolean = true,
    startupPromptsError: String? = null,
    onStartupPromptsChange: ((Boolean) -> Unit)? = null,
) {
    val backStack = LocalBackStack.current
    if (viewModel != null) {
        ResultEffect<WeekSelection> { viewModel.setWeek(it.week, it.date) }
        val snackbar = LocalSnackbarHostState.current
        val saveFailed = stringResource(Res.string.save_failed)
        LaunchedEffect(viewModel, saveFailed) {
            viewModel.weekSaveErrors.collect { snackbar.showSnackbar(saveFailed) }
        }
    }
    val today = rememberCurrentDate()
    LaunchedEffect(today) { viewModel?.updateDate(today) }

    // 打开项目仓库
    val uriHandler = LocalUriHandler.current

    // 高斯模糊
    val sky = rememberSky()

    // 主题模式
    val themeMode = viewModel?.themeMode?.collectAsState()?.value ?: ThemeMode.Auto

    // 周次
    val week = viewModel?.week?.collectAsState()?.value ?: AcademicWeekSelection()
    val weekSetting = WeekSettingRoute(week.week ?: 0, week.manual, today)
    val demoMode = viewModel?.demoMode?.collectAsState()?.value == true
    val demoModeLabel = stringResource(Res.string.demo_mode)
    val demoModeError = viewModel?.demoModeError?.collectAsState()?.value
    val connection = if (viewModel != null) koinInject<WebVpnSession>() else null
    val connectionState = connection?.state?.collectAsState()?.value
    LaunchedEffect(connection) { connection?.initialize() }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopBar(
                onBack = {
                    backStack.removeLastOrNull()
                },
                modifier = Modifier.cloudy(sky = sky),
            )
        },
    ) { innerPadding ->
        AnimatedLazyColumn(
            modifier = Modifier.sky(sky = sky),
            contentPadding = innerPadding + PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "app") {
                // 应用信息卡片
                AppCard(
                    onOpenProject = { uriHandler.openUri(PROJECT_URL) },
                    onUpdate = onUpdate,
                    updateLabel = updateLabel,
                )
            }

            item(key = "theme") {
                // 主题模式
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    ThemeModeSetting(
                        themeMode = themeMode, onThemeModeChange = { viewModel?.setThemeMode(it) },
                        modifier = Modifier.fillMaxWidth().padding(16.dp)
                    )
                }
            }

            item(key = "language") { LanguageSetting(viewModel != null) }

            item(key = "week") {
                // 周次设置
                PomSettingRow(
                    stringResource(Res.string.week), Icons.Rounded.CalendarMonth, 2,
                    trailing = {
                        val label = stringResource(Res.string.week_number, weekSetting.week)
                        Text(
                            if (week.week != null && !week.manual) "${stringResource(Res.string.auto)} · $label" else label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    onClick = { backStack.add(weekSetting) })
            }

            item(key = "connection") {
                PomSettingRow(
                    stringResource(Res.string.connection_method), Icons.Rounded.Language, 3,
                    trailing = {
                        Text(connectionState?.policy?.let { connectionPolicyLabel(it) }
                            ?: stringResource(Res.string.auto),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary)
                    },
                    onClick = { backStack.add(ConnectionSettingsRoute) })
            }

            item(key = "replacements") {
                PomSettingRow(
                    stringResource(Res.string.name_replacements), Icons.Rounded.Domain, 4,
                    onClick = { backStack.add(ClassroomRulesRoute) })
            }

            if (onStartupPromptsChange != null) item(key = "startup") {
                PomSettingRow(
                    stringResource(Res.string.update_startup_prompt),
                    Icons.Outlined.Notifications,
                    0,
                    modifier = Modifier.semantics {
                        role = Role.Switch
                        toggleableState = ToggleableState(startupPromptsEnabled)
                    },
                    trailing = { Switch(checked = startupPromptsEnabled, onCheckedChange = null) },
                    onClick = { onStartupPromptsChange(!startupPromptsEnabled) },
                )
                startupPromptsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

            item(key = "history") {
                PomSettingRow(
                    stringResource(Res.string.version_history),
                    Icons.Outlined.History,
                    0,
                    onClick = { backStack.add(VersionHistoryRoute) })
            }

            item(key = "demo") {
                PomSettingRow(
                    demoModeLabel, Icons.Rounded.Science, 1,
                    modifier = Modifier.semantics {
                        role = Role.Switch
                        toggleableState = ToggleableState(demoMode)
                    },
                    trailing = { Switch(checked = demoMode, onCheckedChange = null) },
                    onClick = { viewModel?.setDemoMode(!demoMode) })
                demoModeError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }

        }
    }
}

@Composable
private fun LanguageSetting(enabled: Boolean) {
    val preferences = if (enabled) koinInject<AppLanguageSettings>() else null
    val language = LocalAppLanguage.current
    val saveError = stringResource(Res.string.language_save_failed)
    val snackbar = if (enabled) LocalSnackbarHostState.current else null
    val scope = rememberCoroutineScope()
    var expanded by remember { mutableStateOf(false) }

    val selectLanguage: (AppLanguage) -> Unit = { choice ->
        expanded = false
        if (preferences != null && choice != language) scope.launch {
            try {
                preferences.set(choice)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbar?.showSnackbar(saveError)
            }
        }
    }

    PomSettingRow(
        title = stringResource(Res.string.app_language),
        icon = Icons.Rounded.Language,
        variant = 0,
        trailing = {
            Box {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        stringResource(language.title),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    AppLanguage.entries.forEach { choice ->
                        DropdownMenuItem(
                            text = { Text(stringResource(choice.title)) },
                            trailingIcon = if (choice == language) ({
                                Icon(
                                    Icons.Rounded.Check,
                                    contentDescription = null
                                )
                            }) else null,
                            onClick = { selectLanguage(choice) },
                        )
                    }
                }
            }
        },
        onClick = { expanded = true },
    )
}

/**
 * 顶部导航。
 */
@Composable
private fun TopBar(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PomTopAppBar(
        title = {
            Text(
                stringResource(Res.string.settings),
            )
        },
        modifier = modifier,
        navigationIcon = {
            // 返回按钮
            BackIconButton(
                onClick = onBack,
            )
        },
    )
}

/**
 * 应用信息卡片。
 */
@Composable
private fun AppCard(
    onOpenProject: () -> Unit,
    onUpdate: (() -> Unit)?,
    updateLabel: String,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        onClick = onUpdate ?: onOpenProject,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
        ) {
            val appName = stringResource(Res.string.app_name)
            val nameStyle = MaterialTheme.typography.titleMedium
            val labelStyle = MaterialTheme.typography.labelSmall
            val textMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val name: @Composable (Modifier) -> Unit = { nameModifier ->
                Row(
                    nameModifier,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = MaterialTheme.shapes.small) {
                        Image(
                            painter = painterResource(Res.drawable.ic_logo),
                            contentDescription = stringResource(Res.string.logo),
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Text(appName, color = MaterialTheme.colorScheme.primary, style = nameStyle)
                }
            }
            val updateBadge: @Composable () -> Unit = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text(updateLabel, Modifier.padding(horizontal = 4.dp), style = labelStyle)
                }
            }
            val version: @Composable () -> Unit = {
                Text(
                    BuildConfig.versionName,
                    color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val requiredWidth = remember(appName, nameStyle, updateLabel, labelStyle, textMeasurer, density) {
                    val nameWidth = textMeasurer.measure(appName, style = nameStyle).size.width
                    val badgeWidth = textMeasurer.measure(updateLabel, style = labelStyle).size.width
                    with(density) { (nameWidth + badgeWidth).toDp() } + 32.dp + 16.dp
                }
                if (onUpdate != null && requiredWidth > maxWidth) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            name(Modifier.weight(1f))
                            version()
                        }
                        updateBadge()
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        name(Modifier.weight(1f))
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (onUpdate != null) updateBadge()
                            version()
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // GitHub 仓库链接
            Text(
                PROJECT_URL,
                modifier = if (onUpdate != null) Modifier.clickable(onClick = onOpenProject) else Modifier,
                color = MaterialTheme.colorScheme.outlineVariant,
                style = MaterialTheme.typography.labelSmall,
            )

            // 开发者
            Text(
                stringResource(Res.string.dev_by_chow),
                color = MaterialTheme.colorScheme.outlineVariant,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

/**
 * 主题模式设置。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemeModeSetting(
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val options = ThemeMode.entries.map { mode ->
        val (label, icon) = when (mode) {
            ThemeMode.Auto -> Res.string.auto to Icons.TwoTone.AutoMode
            ThemeMode.Light -> Res.string.light to Icons.TwoTone.LightMode
            ThemeMode.Dark -> Res.string.dark to Icons.TwoTone.DarkMode
        }
        Triple(mode, stringResource(label), icon)
    }
    val style = MaterialTheme.typography.labelLarge
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(Res.string.theme_mode),
            modifier = Modifier.padding(horizontal = 4.dp),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleSmall,
        )
        BoxWithConstraints {
            val arrangement = ButtonGroupDefaults.HorizontalArrangement
            val buttonWidth = (maxWidth - arrangement.spacing * (options.size - 1)) / options.size
            val labelWidth = remember(options, style, textMeasurer, density) {
                val widest = options.maxOf { (_, label) ->
                    textMeasurer.measure(label, style = style, maxLines = 1).size.width
                }
                with(density) { widest.toDp() }
            }
            val standardPadding = ButtonDefaults.ButtonWithIconContentPadding
            val standardWidth = labelWidth + ButtonDefaults.IconSize + ButtonDefaults.IconSpacing +
                    standardPadding.calculateLeftPadding(layoutDirection) + standardPadding.calculateRightPadding(
                layoutDirection
            )
            val compact = standardWidth > buttonWidth
            val showIcon = !compact || labelWidth + 28.dp <= buttonWidth
            ButtonGroup(overflowIndicator = { ButtonGroupDefaults.OverflowIndicator(menuState = it) }) {
                options.forEach { (mode, label, icon) ->
                    if (!compact) {
                        toggleableItem(
                            themeMode == mode, label, { onThemeModeChange(mode) },
                            icon = { Icon(icon, null) }, weight = 1f
                        )
                    } else {
                        customItem(
                            buttonGroupContent = {
                                val interaction = remember { MutableInteractionSource() }
                                val padding = PaddingValues(
                                    horizontal = 4.dp,
                                    vertical = standardPadding.calculateTopPadding()
                                )
                                ToggleButton(
                                    checked = themeMode == mode,
                                    onCheckedChange = { onThemeModeChange(mode) },
                                    modifier = Modifier.weight(1f)
                                        .animateWidth(interaction, compressionLimit = padding),
                                    interactionSource = interaction,
                                    contentPadding = padding,
                                ) {
                                    if (showIcon) {
                                        Icon(icon, null, Modifier.size(16.dp))
                                        Spacer(Modifier.size(4.dp))
                                    }
                                    Text(label, style = style, maxLines = 1, softWrap = false)
                                }
                            },
                            menuContent = { menu ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    leadingIcon = { Icon(icon, null) },
                                    onClick = {
                                        onThemeModeChange(mode)
                                        menu.dismiss()
                                    })
                            },
                        )
                    }
                }
            }
        }
    }
}

/** 周次独立选择目的地，设置页只展示当前值。 */
@Composable
private fun WeekSettingSheet(route: WeekSettingRoute) {
    var draft by rememberSaveable { mutableIntStateOf(route.week.coerceIn(0, 20)) }
    val backStack = LocalBackStack.current
    val results = LocalResultEventBus.current
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Text(
            stringResource(Res.string.set_current_week),
            style = MaterialTheme.typography.titleLarge
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(
                onClick = { draft-- },
                enabled = draft > 0
            ) { Icon(Icons.Rounded.Remove, stringResource(Res.string.previous_week)) }
            Text(
                stringResource(Res.string.week_number, draft),
                Modifier.weight(1f),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center
            )
            FilledTonalIconButton(
                onClick = { draft++ },
                enabled = draft < 20
            ) { Icon(Icons.Rounded.Add, stringResource(Res.string.next_week)) }
        }
        val weekLabel = stringResource(Res.string.week)
        Column {
            Slider(
                value = draft.toFloat(),
                onValueChange = { draft = it.roundToInt() },
                valueRange = 0f..20f,
                steps = 19,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = weekLabel })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    stringResource(Res.string.week_zero),
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    stringResource(Res.string.week_twenty),
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
        Text(
            stringResource(Res.string.week_tooltip), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                results.sendResult(WeekSelection(draft, route.date))
                backStack.removeLastOrNull()
            }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(Res.string.apply)) }
            if (route.manual) {
                TextButton(
                    onClick = {
                        results.sendResult(WeekSelection(null, route.date))
                        backStack.removeLastOrNull()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(Res.string.reset_to_automatic_week)) }
            }
        }
    }
}
