package com.chow.pomegranate.ui.screen.main.modules

import com.chow.pomegranate.ui.screen.main.LocalSideNavigation
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.experimental_badge
import com.chow.pomegranate.modules_academic_management
import com.chow.pomegranate.modules_daily_academic
import com.chow.pomegranate.modules_tools
import com.chow.pomegranate.repository.AppPreferenceRepository
import com.chow.pomegranate.save_failed
import com.chow.pomegranate.ui.component.ExpressiveIconBadge
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.scaleBetween
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.cet.CetRoute
import com.chow.pomegranate.ui.screen.career.CareerTalkRoute
import com.chow.pomegranate.ui.screen.contact.ContactRoute
import com.chow.pomegranate.ui.screen.exam.ExamRoute
import com.chow.pomegranate.ui.screen.feature.AcademicAlertRoute
import com.chow.pomegranate.ui.screen.feature.CampusCalendarRoute
import com.chow.pomegranate.ui.screen.feature.ExemptionRoute
import com.chow.pomegranate.ui.screen.feature.GraduationAuditRoute
import com.chow.pomegranate.ui.screen.feature.AcademicPlanRoute
import com.chow.pomegranate.ui.screen.feature.AcademicProgramRoute
import com.chow.pomegranate.ui.screen.feature.AcademicProgressRoute
import com.chow.pomegranate.ui.screen.feature.CourseSelectionRoute
import com.chow.pomegranate.ui.screen.feature.CourseTimetableRoute
import com.chow.pomegranate.ui.screen.feature.ExtracurricularRoute
import com.chow.pomegranate.ui.screen.feature.TeachersRoute
import com.chow.pomegranate.ui.screen.library.LibraryRoute
import com.chow.pomegranate.ui.screen.notice.NoticeRoute
import com.chow.pomegranate.ui.screen.otp.OtpRoute
import com.chow.pomegranate.ui.screen.transcript.TranscriptRoute
import com.chow.pomegranate.ui.screen.campusmap.CampusMapRoute
import com.chow.pomegranate.ui.screen.campuscard.CampusCardRoute
import com.chow.pomegranate.ui.screen.websites.WebsitesRoute
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Serializable
data object ModulesRoute : NavKey

// 卡片宽度只随窗口连续变化。增减一列时不再把剩余宽度重新平分给所有卡片。
internal fun moduleTileWidth(windowWidth: Dp, fontScale: Float): Dp {
    val minimum = 76.dp * fontScale.coerceAtLeast(1f)
    val preferred = if (windowWidth < 400.dp) {
        windowWidth.scaleBetween(346.dp, 400.dp, 76.dp, 88.dp)
    } else {
        windowWidth.scaleBetween(400.dp, 1040.dp, 88.dp, 96.dp)
    }
    return maxOf(minimum, preferred)
}

private val ModuleLabelHorizontalPadding = 4.dp
private val CompactModuleMinHeight = 72.dp
private val CompactModuleBadgeSize = 34.dp
private val CompactModuleContentSpacing = 4.dp
private val CompactModuleVerticalPadding = 6.dp

private class ModuleSection(val title: StringResource, val groups: List<List<Module>>) {
    val modules = groups.flatten()
}

private val moduleSections = listOf(
    ModuleSection(
        Res.string.modules_tools,
        listOf(
            Module.OTP, Module.EmergencyContact, Module.Teachers, Module.UsefulWebsites,
            Module.CampusMap, Module.CampusCard, Module.Library, Module.CareerTalks,
        ).map { listOf(it) },
    ),
    ModuleSection(
        Res.string.modules_daily_academic,
        listOf(
            listOf(Module.CourseSelection),
            listOf(Module.CourseTimetable, Module.CampusCalendar),
            listOf(Module.ExamSchedule, Module.CET),
            listOf(Module.Transcript, Module.Exemption),
            listOf(Module.AcademicNotice),
        ),
    ),
    ModuleSection(
        Res.string.modules_academic_management,
        listOf(
            listOf(Module.AcademicProgram, Module.AcademicPlan),
            listOf(Module.AcademicProgress, Module.AcademicAlert),
            listOf(Module.Extracurricular),
            listOf(Module.GraduationAudit),
        ),
    ),
)

@Composable
fun ModulesScreen() {
    val preferences = koinInject<AppPreferenceRepository>()
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val saveFailed = stringResource(Res.string.save_failed)
    ModulesContent { module ->
        scope.launch {
            runCatching { preferences.set(PreferenceKeys.LAST_MODULE, module.name) }
                .onFailure { snackbar.showSnackbar(it.message ?: saveFailed) }
        }
    }
}

// 只动画位置，切换卡片分组时不让新旧内容交叉淡入淡出。
private fun LazyGridItemScope.modulePlacement() = Modifier.animateItem(
    fadeInSpec = null,
    placementSpec = tween(150),
    fadeOutSpec = null,
)

/** 按业务关系连接入口，连接组内各功能依旧独立导航。 */
@Composable
private fun ModulesContent(onModuleOpened: (Module) -> Unit = {}) {
    val backStack = LocalBackStack.current
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceAtLeast(1f)
    val layoutDirection = LocalLayoutDirection.current
    val open: (Module) -> Unit = { module -> onModuleOpened(module); backStack.add(module.route()) }
    Scaffold { innerPadding ->
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            // 侧栏展开时预留其最终宽度，避免同一次拖动中网格先变宽、再变窄。
            val sideNavigation = LocalSideNavigation.current != null
            // 系统竖栏占用的是安全区，卡片按实际可用宽度缩放。
            val windowWidth = if (sideNavigation) {
                maxWidth - innerPadding.calculateStartPadding(layoutDirection) -
                    innerPadding.calculateEndPadding(layoutDirection)
            } else {
                with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
            }
            val compact = maxWidth < 600.dp || windowWidth < 600.dp + 80.dp
            val minTileWidth = 76.dp * fontScale
            val tileWidth = moduleTileWidth(windowWidth, fontScale)
            val spacing = windowWidth.scaleBetween(400.dp, 680.dp, 6.dp, 8.dp)
            val sidePadding = windowWidth.scaleBetween(400.dp, 680.dp, 12.dp, 16.dp)
            val contentPadding = innerPadding + PaddingValues(
                start = sidePadding,
                top = 16.dp,
                end = sidePadding,
                bottom = if (sideNavigation) 16.dp else 104.dp,
            )
            val contentWidth = with(density) {
                constraints.maxWidth - contentPadding.calculateStartPadding(layoutDirection).roundToPx() -
                    contentPadding.calculateEndPadding(layoutDirection).roundToPx()
            }
            val singleColumn = with(density) {
                contentWidth < 2 * tileWidth.roundToPx() + spacing.roundToPx()
            }
            val labelWidth = with(density) { tileWidth.roundToPx() - 2 * ModuleLabelHorizontalPadding.roundToPx() }
            val cardHeights = if (compact && !singleColumn) {
                moduleSections.map { compactCardHeight(it.modules, labelWidth) }
            } else {
                emptyList()
            }
            LazyVerticalGrid(
                columns = if (singleColumn) GridCells.Fixed(1) else GridCells.FixedSize(tileWidth),
                modifier = Modifier.widthIn(max = 1000.dp).fillMaxSize(),
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(spacing),
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                moduleSections.forEachIndexed { index, section ->
                    item(key = "header-$index", contentType = "header", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            stringResource(section.title),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = modulePlacement().padding(
                                start = 4.dp,
                                top = if (index == 0) 0.dp else 16.dp,
                                bottom = 4.dp,
                            ),
                        )
                    }
                    if (compact) {
                        val cardHeight = cardHeights.getOrElse(index) { CompactModuleMinHeight }
                        items(section.modules, key = { it.name }, contentType = { "compact" }) { module ->
                            ModuleItem(
                                module,
                                onClick = { open(module) },
                                modifier = modulePlacement(),
                                compact = true,
                                wide = singleColumn,
                                compactCardHeight = cardHeight,
                            )
                        }
                    } else {
                        items(
                            section.groups,
                            key = { group -> group.first().name },
                            contentType = { it.size },
                            span = { group ->
                                val span = if (group.singleOrNull() == Module.CourseSelection) 2 else group.size
                                GridItemSpan(span.coerceAtMost(maxLineSpan))
                            },
                        ) { group ->
                            if (group.size == 1) {
                                val module = group.single()
                                ModuleItem(
                                    module,
                                    onClick = { open(module) },
                                    modifier = modulePlacement(),
                                    wide = module == Module.CourseSelection,
                                )
                            } else {
                                ConnectedModules(group, minTileWidth, open, modulePlacement())
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun compactCardHeight(modules: List<Module>, labelWidth: Int): Dp {
    val labels = modules.map { stringResource(it.label) }
    val style = MaterialTheme.typography.labelMedium
    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    // 窗口连续缩放时，只对超过可用宽度的标题重新计算换行高度。
    val naturalSizes = remember(labels, style, textMeasurer) {
        labels.map { textMeasurer.measure(it, style = style).size }
    }
    val labelHeight = remember(naturalSizes, labels, style, textMeasurer, labelWidth) {
        val constraints = Constraints(maxWidth = labelWidth.coerceAtLeast(1))
        labels.indices.maxOf { index ->
            val size = naturalSizes[index]
            if (size.width <= constraints.maxWidth) size.height
            else textMeasurer.measure(labels[index], style = style, constraints = constraints).size.height
        }
    }
    return with(LocalDensity.current) {
        val contentHeight = labelHeight + CompactModuleBadgeSize.roundToPx() +
            CompactModuleContentSpacing.roundToPx() + 2 * CompactModuleVerticalPadding.roundToPx()
        maxOf(CompactModuleMinHeight, contentHeight.toDp())
    }
}

private enum class ModuleConnection { Single, Leading, Middle, Trailing }

private fun moduleConnection(hasPrevious: Boolean, hasNext: Boolean): ModuleConnection = when {
    hasPrevious && hasNext -> ModuleConnection.Middle
    hasPrevious -> ModuleConnection.Trailing
    hasNext -> ModuleConnection.Leading
    else -> ModuleConnection.Single
}

/** 使用 Material3 连接式按钮组的形状与间距 token，外侧圆角、内侧连接。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectedModules(
    modules: List<Module>,
    minTileWidth: Dp,
    onOpen: (Module) -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val spacing = ButtonGroupDefaults.ConnectedSpaceBetween
        val columns = ((maxWidth + spacing) / (minTileWidth + spacing)).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            modules.chunked(columns).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    row.forEachIndexed { index, module ->
                        ModuleItem(
                            module = module,
                            onClick = { onOpen(module) },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            connection = moduleConnection(index > 0, index < row.lastIndex),
                        )
                    }
                }
            }
        }
    }
}

/** 按压轻微收缩，标识使用 Material 官方形状向圆形变换，松手弹回。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ModuleItem(
    module: Module,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    connection: ModuleConnection = ModuleConnection.Single,
    compact: Boolean = false,
    wide: Boolean = false,
    compactCardHeight: Dp = CompactModuleMinHeight,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) .97f else 1f,
        MaterialTheme.motionScheme.fastSpatialSpec(), label = "Module press"
    )
    val colors = MaterialTheme.colorScheme
    // 组外轮廓和普通入口使用同一主题圆角；仅内侧连接角更小。
    val outer = MaterialTheme.shapes.large
    val inner = MaterialTheme.shapes.extraSmall
    val connectedShape = when (connection) {
        ModuleConnection.Leading -> outer.copy(topEnd = inner.topEnd, bottomEnd = inner.bottomEnd)
        ModuleConnection.Trailing -> outer.copy(
            topStart = inner.topStart,
            bottomStart = inner.bottomStart
        )

        ModuleConnection.Middle -> inner
        ModuleConnection.Single -> outer
    }
    val iconBadge: @Composable () -> Unit = {
        ExpressiveIconBadge(
            module.icon,
            module.ordinal,
            pressed,
            Modifier.size(if (compact) CompactModuleBadgeSize else 44.dp),
            iconSize = if (compact) 20.dp else 24.dp,
        )
    }
    val labelStyle = if (compact && !wide) {
        MaterialTheme.typography.labelMedium
    } else {
        MaterialTheme.typography.labelLarge
    }
    val label: @Composable () -> Unit = {
        Text(
            text = stringResource(module.label),
            style = labelStyle,
            textAlign = if (wide) TextAlign.Start else TextAlign.Center,
        )
    }
    FilledTonalButton(
        onClick = onClick,
        interactionSource = interactions,
        shapes = ButtonDefaults.shapes(connectedShape, if (compact) MaterialTheme.shapes.medium else connectedShape),
        modifier = modifier.fillMaxWidth()
            .graphicsLayer { scaleX = scale; scaleY = scale },
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = colors.surfaceContainerLow,
            contentColor = colors.onSurface,
        ),
    ) {
        val minHeight = when {
            !compact -> 90.dp
            wide -> 56.dp
            else -> compactCardHeight
        }
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = minHeight),
            contentAlignment = Alignment.Center,
        ) {
            val horizontalPadding = when {
                compact && wide -> 10.dp
                wide -> 12.dp
                else -> ModuleLabelHorizontalPadding
            }
            val contentModifier = Modifier.fillMaxWidth().padding(
                horizontal = horizontalPadding,
                vertical = if (compact) CompactModuleVerticalPadding else 10.dp,
            )
            if (wide) {
                Row(
                    contentModifier, verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 12.dp),
                ) {
                    iconBadge()
                    Box(Modifier.weight(1f)) { label() }
                }
            } else {
                Column(
                    contentModifier,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (compact) CompactModuleContentSpacing else 6.dp),
                ) {
                    iconBadge()
                    label()
                }
            }
            if (module.experimental) {
                Box(Modifier.matchParentSize(), contentAlignment = Alignment.TopEnd) {
                    ExperimentalModuleBadge(
                        shape = inner.copy(
                            topStart = ZeroCornerSize,
                            topEnd = connectedShape.topEnd,
                            bottomEnd = ZeroCornerSize,
                        ),
                        compact = compact,
                    )
                }
            }
        }
    }
}

@Composable
private fun ExperimentalModuleBadge(
    shape: Shape,
    compact: Boolean,
) {
    val label = stringResource(Res.string.experimental_badge)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        if (compact) {
            Icon(
                imageVector = Icons.Rounded.Science,
                contentDescription = label,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp).size(12.dp),
            )
        } else {
            Text(
                text = label,
                modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = 1.dp, bottom = 1.dp),
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

/**
 * 返回模块对应的路由。
 */
private fun Module.route(): NavKey = when (this) {
    Module.OTP -> OtpRoute
    Module.EmergencyContact -> ContactRoute
    Module.AcademicNotice -> NoticeRoute
    Module.UsefulWebsites -> WebsitesRoute
    Module.CampusMap -> CampusMapRoute()
    Module.Library -> LibraryRoute
    Module.CampusCard -> CampusCardRoute
    Module.CareerTalks -> CareerTalkRoute
    Module.ExamSchedule -> ExamRoute
    Module.CET -> CetRoute
    Module.Transcript -> TranscriptRoute
    Module.CourseSelection -> CourseSelectionRoute
    Module.AcademicAlert -> AcademicAlertRoute
    Module.GraduationAudit -> GraduationAuditRoute
    Module.Exemption -> ExemptionRoute
    Module.Extracurricular -> ExtracurricularRoute
    Module.Teachers -> TeachersRoute
    Module.CampusCalendar -> CampusCalendarRoute
    Module.CourseTimetable -> CourseTimetableRoute
    Module.AcademicPlan -> AcademicPlanRoute
    Module.AcademicProgress -> AcademicProgressRoute
    Module.AcademicProgram -> AcademicProgramRoute
}
