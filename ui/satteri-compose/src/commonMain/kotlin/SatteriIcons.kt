package io.github.dxkbroom.satteri.compose

import androidx.compose.ui.graphics.vector.ImageVector
import com.composables.icons.lucide.Bug
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.ChevronUp
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.CircleQuestionMark
import com.composables.icons.lucide.CircleX
import com.composables.icons.lucide.FileCode
import com.composables.icons.lucide.FileText
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.Lightbulb
import com.composables.icons.lucide.ListChecks
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Quote
import com.composables.icons.lucide.TextAlignStart
import com.composables.icons.lucide.TriangleAlert

internal object SatteriIcons {
    val expand: ImageVector
        get() = Lucide.ChevronDown

    val collapse: ImageVector
        get() = Lucide.ChevronUp

    fun callout(type: String): ImageVector =
        when (type) {
            "info" -> Lucide.Info
            "todo" -> Lucide.ListChecks
            "tip" -> Lucide.Lightbulb
            "success" -> Lucide.CircleCheck
            "question" -> Lucide.CircleQuestionMark
            "warning" -> Lucide.TriangleAlert
            "failure" -> Lucide.CircleX
            "danger" -> Lucide.CircleAlert
            "bug" -> Lucide.Bug
            "example" -> Lucide.FileCode
            "quote" -> Lucide.Quote
            "abstract" -> Lucide.TextAlignStart
            else -> Lucide.FileText
        }
}
