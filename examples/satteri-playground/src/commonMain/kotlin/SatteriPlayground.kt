package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.dxkbroom.uikit.Appearance
import io.github.dxkbroom.uikit.ThemeCatalog
import io.github.dxkbroom.uikit.ThemeMode
import io.github.dxkbroom.uikit.ThemeTransitionHost
import io.github.dxkbroom.uikit.UIKitDefaults
import io.github.dxkbroom.uikit.UIKitTheme
import io.github.dxkbroom.uikit.loadBuiltinThemes
import io.github.dxkbroom.uikit.rememberThemeTransitionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

/** One shared UI: Android, desktop JVM and browser use the same composable. */
@Composable
fun SatteriPlayground(
    readerState: PlaygroundReaderState,
    sharedUrl: String? = null,
    onSharedUrlConsumed: () -> Unit = {},
    backHandler: @Composable (Boolean, () -> Unit) -> Unit = { _, _ -> },
) {
    var preferredAppearance by rememberSaveable { mutableStateOf(ThemeMode.System.name) }
    val mode = ThemeMode.valueOf(preferredAppearance)
    val appearance = appearanceFor(mode, isSystemInDarkTheme())
    val catalog by
        produceState<ThemeCatalog?>(null) {
            value =
                try {
                    loadBuiltinThemes()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
        }
    val tokens =
        remember(catalog, appearance) {
            catalog?.default("chatgpt")?.resolve(appearance)
                ?: if (appearance == Appearance.Dark) UIKitDefaults.dark else UIKitDefaults.light
        }
    val colors = remember(tokens, appearance) { playgroundColorScheme(tokens, appearance) }
    val transition = rememberThemeTransitionState()
    UIKitTheme(tokens) {
        MaterialTheme(colorScheme = colors) {
            ThemeTransitionHost(transition) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val state = readerState
                    val controller = state.controller
                    var preferredReaderMode by rememberSaveable { mutableStateOf<Boolean?>(null) }
                    val readerMode = preferredReaderMode ?: false
                    backHandler(readerMode && controller.canGoBack) { controller.back() }
                    var preferredLibraryPage by rememberSaveable { mutableStateOf<Boolean?>(null) }
                    val pages = rememberSaveableStateHolder()
                    LaunchedEffect(state) { state.start(preferredLibraryPage) }
                    LaunchedEffect(controller.ready) {
                        if (controller.ready) {
                            if (preferredReaderMode == null)
                                preferredReaderMode = controller.library.active != null
                            snapshotFlow { controller.showLibrary }
                                .collect { preferredLibraryPage = it }
                        }
                    }
                    LaunchedEffect(sharedUrl, controller.ready) {
                        if (sharedUrl != null && controller.ready) {
                            preferredReaderMode = true
                            val source = githubSource(sharedUrl)
                            val request = controller.open(sharedUrl)
                            if (request != null)
                                snapshotFlow { controller.pending }.first { it != request }
                            if (
                                source != null &&
                                    controller.storageAvailable &&
                                    controller.library.find(source) != null
                            ) {
                                snapshotFlow {
                                    controller.lastPersisted?.find(source) != null ||
                                        controller.storageError != null
                                }
                                    .first { it }
                            }
                            onSharedUrlConsumed()
                        }
                    }
                    val navigation: @Composable () -> Unit = {
                        PlaygroundNavigation(
                            readerMode,
                            controller,
                            { preferredReaderMode = false },
                            { preferredReaderMode = true },
                            appearance,
                            mode,
                            { next -> transition.change { preferredAppearance = next.name } },
                        )
                    }
                    val modifier =
                        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 8.dp)
                    if (readerMode) {
                        pages.SaveableStateProvider("github") {
                            GithubReaderScreen(controller, navigation, modifier)
                        }
                    } else {
                        pages.SaveableStateProvider("sample") {
                            MarkdownPreview(navigation, modifier)
                        }
                    }
                }
            }
        }
    }
}

/** Shared compact, accessible menu trigger using Material's own animated indicator. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MenuButton(
    label: String,
    expanded: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: PlaygroundIcon? = null,
) {
    TextButton(onClick = onClick, enabled = enabled) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            icon?.let { ActionIcon(it, Modifier.size(18.dp)) }
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
        ExposedDropdownMenuDefaults.TrailingIcon(
            expanded = expanded,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun rememberReaderState(platform: ReaderPlatform): PlaygroundReaderState {
    val scope = rememberCoroutineScope()
    val state = remember(platform, scope) { PlaygroundReaderState(platform, scope) }
    DisposableEffect(state) {
        onDispose { state.close() }
    }
    return state
}
