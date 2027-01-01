@file:OptIn(
    androidx.compose.foundation.style.ExperimentalFoundationStyleApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package io.github.dxkbroom.examples.uikit.gallery

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.Bookmark
import com.composables.icons.lucide.BookmarkCheck
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.LayoutDashboard
import com.composables.icons.lucide.ListTree
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Monitor
import com.composables.icons.lucide.Moon
import com.composables.icons.lucide.MousePointer2
import com.composables.icons.lucide.Palette
import com.composables.icons.lucide.PanelLeft
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.Sun
import io.github.dxkbroom.uikit.Action
import io.github.dxkbroom.uikit.ActionBar
import io.github.dxkbroom.uikit.ActionPlacement
import io.github.dxkbroom.uikit.AdaptiveSidebar
import io.github.dxkbroom.uikit.Appearance
import io.github.dxkbroom.uikit.FeedbackIconButton
import io.github.dxkbroom.uikit.IconButton
import io.github.dxkbroom.uikit.LocalUIKitTheme
import io.github.dxkbroom.uikit.NavigationRow
import io.github.dxkbroom.uikit.ThemeCatalog
import io.github.dxkbroom.uikit.ThemeMode
import io.github.dxkbroom.uikit.ThemeSelection
import io.github.dxkbroom.uikit.ThemeTransitionHost
import io.github.dxkbroom.uikit.ToggleIconButton
import io.github.dxkbroom.uikit.ToggleRow
import io.github.dxkbroom.uikit.Tokens
import io.github.dxkbroom.uikit.UIKitDefaults
import io.github.dxkbroom.uikit.UIKitTheme
import io.github.dxkbroom.uikit.loadBuiltinThemes
import io.github.dxkbroom.uikit.plainTextClipEntry
import io.github.dxkbroom.uikit.rememberActionFeedbackState
import io.github.dxkbroom.uikit.rememberThemeTransitionState
import io.github.dxkbroom.uikit.resolveTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private const val ExampleSnippet = "val answer = 42"

private enum class Section(val title: String) {
    Overview("Overview"),
    Actions("Actions"),
    Tree("Tree view"),
    Themes("Themes"),
}

private sealed interface CatalogLoad {
    data object Loading : CatalogLoad

    data class Ready(val catalog: ThemeCatalog) : CatalogLoad

    data object Failed : CatalogLoad
}

/** App-level navigation, settings and example state. UIKit owns reusable component behavior. */
@Composable
fun Gallery(onAppearanceChange: (Appearance) -> Unit = {}) {
    var attempt by remember { mutableIntStateOf(0) }
    val load by
        produceState<CatalogLoad>(CatalogLoad.Loading, attempt) {
            value = CatalogLoad.Loading
            value =
                try {
                    CatalogLoad.Ready(loadBuiltinThemes())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    CatalogLoad.Failed
                }
        }
    when (val result = load) {
        is CatalogLoad.Ready -> GalleryContent(result.catalog, onAppearanceChange)
        CatalogLoad.Loading -> GalleryStartup("Loading themes…")
        CatalogLoad.Failed -> GalleryStartup("Unable to load bundled themes") { attempt++ }
    }
}

@Composable
private fun GalleryStartup(status: String, retry: (() -> Unit)? = null) {
    UIKitTheme(UIKitDefaults.dark) {
        val colors = LocalUIKitTheme.current
        Box(
            Modifier.fillMaxSize().background(colors.surface).safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Label("UIKit", size = 24, bold = true)
                Label(
                    status,
                    muted = true,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                if (retry != null) {
                    IconButton(Lucide.RefreshCw, "Retry loading themes", retry)
                }
            }
        }
    }
}

@Composable
private fun GalleryContent(
    catalog: ThemeCatalog,
    onAppearanceChange: (Appearance) -> Unit,
) {
    var familyId by rememberSaveable { mutableStateOf("chatgpt") }
    var lightId by rememberSaveable { mutableStateOf<String?>(null) }
    var darkId by rememberSaveable { mutableStateOf<String?>(null) }
    var modeName by rememberSaveable { mutableStateOf(ThemeMode.Dark.name) }
    var desktopSidebarOpen by rememberSaveable { mutableStateOf(true) }
    var mobileSidebarOpen by rememberSaveable { mutableStateOf(false) }
    var sectionName by rememberSaveable { mutableStateOf(Section.Overview.name) }
    var bookmarked by rememberSaveable { mutableStateOf(false) }
    var animateThemes by rememberSaveable { mutableStateOf(true) }
    var feedback by remember { mutableStateOf("Ready") }

    val theme =
        remember(catalog, familyId, lightId, darkId) {
            restoredTheme(catalog, familyId, lightId, darkId)
        }
    val mode = ThemeMode.entries.firstOrNull { it.name == modeName } ?: ThemeMode.Dark
    val section = Section.entries.firstOrNull { it.name == sectionName } ?: Section.Overview
    val systemDark = isSystemInDarkTheme()
    val appearance =
        when (mode) {
            ThemeMode.System -> if (systemDark) Appearance.Dark else Appearance.Light
            ThemeMode.Light -> Appearance.Light
            ThemeMode.Dark -> Appearance.Dark
        }
    val actualAppearance = theme.variant(appearance).appearance
    val systemBars by rememberUpdatedState(onAppearanceChange)
    LaunchedEffect(actualAppearance) { systemBars(actualAppearance) }

    val themeTransition = rememberThemeTransitionState(animationsEnabled = animateThemes)
    val directCopy = rememberActionFeedbackState()
    val directDownload = rememberActionFeedbackState()
    val toolbarCopy = rememberActionFeedbackState()
    val toolbarDownload = rememberActionFeedbackState()
    val failureDemo = rememberActionFeedbackState()
    val clipboard = LocalClipboard.current
    val copySample: suspend () -> Unit = {
        clipboard.setClipEntry(plainTextClipEntry(ExampleSnippet))
        feedback = "Copied sample"
    }
    val copyFailure: (Throwable) -> Unit = { feedback = "Clipboard unavailable" }
    val toggleBookmark: (Boolean) -> Unit = {
        bookmarked = it
        feedback = if (it) "Bookmarked" else "Bookmark removed"
    }
    val downloadDemo: suspend () -> Unit = {
        feedback = "Preparing demo…"
        delay(420)
        feedback = "Download demo completed"
    }

    UIKitTheme(theme, mode) {
        ThemeTransitionHost(themeTransition) {
            val colors = LocalUIKitTheme.current
            BoxWithConstraints(
                Modifier.fillMaxSize().background(colors.surface).safeDrawingPadding(),
            ) {
                val mobile = maxWidth < colors.metrics.panelBreakpoint
                val sidebar = if (mobile) mobileSidebarOpen else desktopSidebarOpen
                val setSidebar: (Boolean) -> Unit = {
                    if (mobile) mobileSidebarOpen = it else desktopSidebarOpen = it
                }
                AdaptiveSidebar(
                    open = sidebar,
                    onOpenChange = setSidebar,
                    sidebar = {
                        GalleryNavigation(
                            section = section,
                            mobile = mobile,
                            onClose = { setSidebar(false) },
                            onSelect = {
                                sectionName = it.name
                                if (mobile) setSidebar(false)
                            },
                        )
                    },
                ) { narrow ->
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!narrow) {
                                IconButton(
                                    Lucide.PanelLeft,
                                    if (sidebar) "Close navigation" else "Open navigation",
                                    { setSidebar(!sidebar) },
                                )
                            }
                            Label(
                                section.title,
                                16,
                                modifier = Modifier.weight(1f).padding(start = 8.dp),
                                bold = true,
                            )
                            IconButton(
                                if (actualAppearance == Appearance.Dark) Lucide.Sun
                                else Lucide.Moon,
                                "Toggle light or dark",
                                {
                                    themeTransition.change {
                                        modeName =
                                            if (
                                                modeName == ThemeMode.Dark.name ||
                                                    (modeName == ThemeMode.System.name &&
                                                        systemDark)
                                            )
                                                ThemeMode.Light.name
                                            else ThemeMode.Dark.name
                                    }
                                },
                            )
                            if (narrow) {
                                IconButton(
                                    Lucide.PanelLeft,
                                    "Open navigation",
                                    { setSidebar(true) },
                                )
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
                        Column(
                            Modifier.weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(if (narrow) 16.dp else 32.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            if (section == Section.Tree) {
                                JsonInspector(!narrow)
                            } else if (section == Section.Themes) {
                                ThemeGallery(
                                    catalog = catalog,
                                    theme = theme,
                                    appearance = appearance,
                                    mode = mode,
                                    animateThemes = animateThemes,
                                    onFamilyChange = { family ->
                                        if (family != theme.family.id) {
                                            themeTransition.change {
                                                familyId = family
                                                lightId = null
                                                darkId = null
                                            }
                                        }
                                    },
                                    onFlavorChange = { variant ->
                                        themeTransition.change {
                                            if (appearance == Appearance.Dark) darkId = variant
                                            else lightId = variant
                                        }
                                    },
                                    onModeChange = { next ->
                                        if (mode != next)
                                            themeTransition.change { modeName = next.name }
                                    },
                                    onAnimationChange = { animateThemes = it },
                                )
                            } else {
                                Label(
                                    if (section == Section.Actions) "Adaptive action bar"
                                    else "Components",
                                    25,
                                    bold = true,
                                )
                                Label("Native Compose Styles", muted = true)
                                DemoCard("Action feedback") {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        FeedbackIconButton(
                                            icon = Lucide.Copy,
                                            label = "Copy",
                                            action = copySample,
                                            state = directCopy,
                                            onError = copyFailure,
                                        )
                                        ToggleIconButton(
                                            bookmarked,
                                            toggleBookmark,
                                            Lucide.Bookmark,
                                            Lucide.BookmarkCheck,
                                            "Bookmark",
                                        )
                                        FeedbackIconButton(
                                            icon = Lucide.Download,
                                            label = "Download demo",
                                            action = downloadDemo,
                                            state = directDownload,
                                        )
                                        IconButton(Lucide.Copy, "Disabled", {}, enabled = false)
                                    }
                                    Label(
                                        feedback,
                                        muted = true,
                                        modifier =
                                            Modifier.semantics {
                                                liveRegion = LiveRegionMode.Polite
                                            },
                                    )
                                    BasicText(
                                        ExampleSnippet,
                                        style =
                                            colors.typography.code.copy(
                                                color = colors.muted,
                                                fontSize = 12.sp,
                                            ),
                                    )
                                }
                                DemoCard("Action bar", padding = 12) {
                                    BoxWithConstraints {
                                        val actionWidth =
                                            (maxWidth - 72.dp).coerceIn(
                                                48.dp,
                                                if (narrow) 144.dp else 240.dp,
                                            )
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Label("README.md", modifier = Modifier.weight(1f))
                                            ActionBar(
                                                listOf(
                                                    Action.OneShot(
                                                        id = "copy",
                                                        label = "Copy",
                                                        icon = Lucide.Copy,
                                                        state = toolbarCopy,
                                                        action = copySample,
                                                        placement = ActionPlacement.Pinned,
                                                        onError = copyFailure,
                                                    ),
                                                    Action.Command(
                                                        "find",
                                                        "Find in file",
                                                        Lucide.Search,
                                                        { feedback = "Find action selected" },
                                                        ActionPlacement.Prioritized(3),
                                                    ),
                                                    Action.Toggle(
                                                        "bookmark",
                                                        "Bookmark",
                                                        Lucide.Bookmark,
                                                        Lucide.BookmarkCheck,
                                                        bookmarked,
                                                        toggleBookmark,
                                                        ActionPlacement.Prioritized(2),
                                                    ),
                                                    Action.OneShot(
                                                        id = "download",
                                                        label = "Download demo",
                                                        icon = Lucide.Download,
                                                        state = toolbarDownload,
                                                        action = downloadDemo,
                                                        placement = ActionPlacement.Prioritized(1),
                                                    ),
                                                    Action.Command(
                                                        "original",
                                                        "Open original",
                                                        Lucide.ExternalLink,
                                                        {
                                                            feedback =
                                                                "Open original action selected"
                                                        },
                                                        ActionPlacement.Overflow,
                                                    ),
                                                ),
                                                Modifier.width(actionWidth),
                                            )
                                        }
                                    }
                                }
                                if (section == Section.Actions) {
                                    DemoCard("Failure feedback") {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            FeedbackIconButton(
                                                icon = Lucide.RefreshCw,
                                                label = "Run failure demo",
                                                action = {
                                                    delay(350)
                                                    throw IllegalStateException("Simulated failure")
                                                },
                                                state = failureDemo,
                                                onError = {
                                                    feedback = "Demo failure acknowledged"
                                                },
                                            )
                                            Label("Simulated operation", muted = true)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryNavigation(
    section: Section,
    mobile: Boolean,
    onClose: () -> Unit,
    onSelect: (Section) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label("UIKit", 20, bold = true, modifier = Modifier.weight(1f).padding(start = 12.dp))
            if (mobile) IconButton(Lucide.PanelLeft, "Close navigation", onClose)
        }
        Label(
            "GALLERY",
            11,
            muted = true,
            modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
        )
        listOf(
                Section.Overview to Lucide.LayoutDashboard,
                Section.Actions to Lucide.MousePointer2,
                Section.Tree to Lucide.ListTree,
                Section.Themes to Lucide.Palette,
            )
            .forEach { (target, icon) ->
                NavigationRow(icon, target.title, selected = target == section) { onSelect(target) }
            }
        Spacer(Modifier.weight(1f))
        NavigationRow(Lucide.Settings, "Appearance", selected = false) { onSelect(Section.Themes) }
    }
}

@Composable
private fun ThemeGallery(
    catalog: ThemeCatalog,
    theme: ThemeSelection,
    appearance: Appearance,
    mode: ThemeMode,
    animateThemes: Boolean,
    onFamilyChange: (String) -> Unit,
    onFlavorChange: (String) -> Unit,
    onModeChange: (ThemeMode) -> Unit,
    onAnimationChange: (Boolean) -> Unit,
) {
    Label("Theme family", 22, bold = true)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        catalog.families.forEach { family ->
            val choice = catalog.default(family.id)
            val palette =
                if (family.id == theme.family.id) theme.resolve(appearance)
                else choice.resolve(appearance)
            ThemeRow(family.label, palette, theme.family.id == family.id) {
                onFamilyChange(family.id)
            }
        }
    }
    val variants = theme.family.choices(appearance)
    if (variants.size > 1) {
        Label("Flavor", 16, bold = true)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            variants.forEach { variant ->
                val saved = if (appearance == Appearance.Dark) theme.dark else theme.light
                ThemeRow(variant.label, resolveTokens(variant), variant.id == saved) {
                    if (variant.id != saved) onFlavorChange(variant.id)
                }
            }
        }
    }
    Label("Color mode", 16, bold = true)
    Row(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ModeOption(ThemeMode.System, Lucide.Monitor, mode, Modifier.weight(1f), onModeChange)
        ModeOption(ThemeMode.Light, Lucide.Sun, mode, Modifier.weight(1f), onModeChange)
        ModeOption(ThemeMode.Dark, Lucide.Moon, mode, Modifier.weight(1f), onModeChange)
    }
    Label("Motion", 16, bold = true)
    ToggleRow(
        checked = animateThemes,
        onCheckedChange = onAnimationChange,
        icon = Lucide.Palette,
        checkedIcon = Lucide.Check,
        label = "Animate theme changes",
    )
}

@Composable
private fun ModeOption(
    value: ThemeMode,
    icon: ImageVector,
    mode: ThemeMode,
    modifier: Modifier,
    onSelect: (ThemeMode) -> Unit,
) {
    val colors = LocalUIKitTheme.current
    Row(
        modifier
            .heightIn(min = 48.dp)
            .background(
                if (mode == value) colors.selection else colors.raised,
                RoundedCornerShape(8.dp),
            )
            .selectable(mode == value, role = Role.RadioButton) { onSelect(value) }
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Image(icon, null, Modifier.size(16.dp), colorFilter = ColorFilter.tint(colors.text))
        Spacer(Modifier.width(4.dp))
        Label(value.name, size = 12)
    }
}

@Composable
private fun DemoCard(
    title: String,
    padding: Int = 16,
    content: @Composable () -> Unit,
) {
    val colors = LocalUIKitTheme.current
    Column(
        Modifier.fillMaxWidth()
            .background(colors.raised, RoundedCornerShape(10.dp))
            .padding(padding.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Label(title, bold = true)
        content()
    }
}

@Composable
private fun Label(
    value: String,
    size: Int = 14,
    muted: Boolean = false,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
) {
    val tokens = LocalUIKitTheme.current
    BasicText(
        value,
        modifier,
        style =
            tokens.typography.body.copy(
                color = if (muted) tokens.muted else tokens.text,
                fontSize = size.sp,
                lineHeight = (size + 6).sp,
                fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ThemeRow(label: String, palette: Tokens, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalUIKitTheme.current
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(
                if (selected) colors.selection else Color.Transparent,
                RoundedCornerShape(8.dp),
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.border(1.dp, colors.border, RoundedCornerShape(6.dp)).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            listOf(palette.surface, palette.text, palette.focus).forEach { swatch ->
                Box(Modifier.size(12.dp).background(swatch, RoundedCornerShape(3.dp)))
            }
        }
        Label(label, modifier = Modifier.weight(1f))
        if (selected) {
            Image(
                Lucide.Check,
                null,
                Modifier.size(18.dp),
                colorFilter = ColorFilter.tint(colors.text),
            )
        }
    }
}
