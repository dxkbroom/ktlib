package io.github.dxkbroom.uikit

import androidx.compose.ui.platform.ClipEntry

/** Creates a plain-text clipboard entry for use with Compose's suspend Clipboard API. */
expect fun plainTextClipEntry(text: String): ClipEntry
