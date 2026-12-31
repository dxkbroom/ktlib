package io.github.dxkbroom.examples.satteri.playground

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ArrowLeft
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.Bookmark
import com.composables.icons.lucide.BookmarkCheck
import com.composables.icons.lucide.Columns2
import com.composables.icons.lucide.Eye
import com.composables.icons.lucide.FileText
import com.composables.icons.lucide.FolderTree
import com.composables.icons.lucide.Github
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Moon
import com.composables.icons.lucide.Pencil
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.Settings2
import com.composables.icons.lucide.Sun
import com.composables.icons.lucide.SunMoon
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.Undo2
import com.composables.icons.lucide.X
import io.github.dxkbroom.uikit.AnimatedActionGlyph

internal enum class PlaygroundIcon(val vector: ImageVector) {
    Back(Lucide.ArrowLeft),
    Sample(Lucide.FileText),
    Github(Lucide.Github),
    Library(Lucide.BookOpen),
    Bookmark(Lucide.Bookmark),
    Bookmarked(Lucide.BookmarkCheck),
    Rename(Lucide.Pencil),
    Refresh(Lucide.RefreshCw),
    Undo(Lucide.Undo2),
    Delete(Lucide.Trash2),
    Original(Lucide.Eye),
    Edited(Lucide.Pencil),
    Preview(Lucide.Eye),
    Tree(Lucide.FolderTree),
    Split(Lucide.Columns2),
    Settings(Lucide.Settings2),
    Current(Lucide.FileText),
    Close(Lucide.X),
    ThemeLight(Lucide.Sun),
    ThemeDark(Lucide.Moon),
    ThemeSystem(Lucide.SunMoon),
}

@Composable
internal fun ActionIcon(
    icon: PlaygroundIcon,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    AnimatedActionGlyph(icon.vector, modifier.size(18.dp), enabled = enabled)
}
