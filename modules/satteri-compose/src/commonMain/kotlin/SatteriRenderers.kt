package io.github.dxkbroom.satteri.compose

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.withStyle
import io.github.dxkbroom.satteri.MdBlock
import io.github.dxkbroom.satteri.MdInline
import io.github.dxkbroom.satteri.MdNode
import kotlin.reflect.KClass

/** Exact typed native render overrides, with separate block and inline presentation slots. */
class SatteriRenderers
private constructor(
    private val blocks: Map<KClass<*>, @Composable (MdNode, SatteriBlockScope) -> Unit>,
    private val inlines: Map<KClass<*>, (MdInline, SatteriInlineScope) -> Unit>,
) {
    internal fun block(node: MdNode): (@Composable (MdNode, SatteriBlockScope) -> Unit)? =
        blocks[node::class]

    internal fun inline(node: MdInline): ((MdInline, SatteriInlineScope) -> Unit)? =
        inlines[node::class]

    class Builder internal constructor() {
        private val blocks =
            mutableMapOf<KClass<*>, @Composable (MdNode, SatteriBlockScope) -> Unit>()
        private val inlines = mutableMapOf<KClass<*>, (MdInline, SatteriInlineScope) -> Unit>()

        /** Overrides native block/structural presentation for the exact node type. */
        fun <T : MdNode> block(
            type: KClass<T>,
            render: @Composable (T, SatteriBlockScope) -> Unit,
        ) {
            blocks[type] = { node, scope ->
                @Suppress("UNCHECKED_CAST") render(node as T, scope)
            }
        }

        inline fun <reified T : MdNode> block(
            noinline render: @Composable (T, SatteriBlockScope) -> Unit,
        ) = block(T::class, render)

        /** Overrides inline text rendering; preserves a single selectable AnnotatedString. */
        fun <T : MdInline> inline(type: KClass<T>, render: (T, SatteriInlineScope) -> Unit) {
            inlines[type] = { node, scope ->
                @Suppress("UNCHECKED_CAST") render(node as T, scope)
            }
        }

        inline fun <reified T : MdInline> inline(noinline render: (T, SatteriInlineScope) -> Unit) =
            inline(T::class, render)

        internal fun build() = SatteriRenderers(blocks.toMap(), inlines.toMap())
    }

    companion object {
        val Default = Builder().build()

        operator fun invoke(configure: Builder.() -> Unit): SatteriRenderers =
            Builder().apply(configure).build()
    }
}

/**
 * Scope for a native composable override. Default bypasses this override without bypassing
 * descendants.
 */
class SatteriBlockScope
internal constructor(
    val style: SatteriMarkdownStyle,
    /** Content modifier. Host node modifiers are applied once by the outer node wrapper. */
    val modifier: Modifier,
    private val default: @Composable () -> Unit,
    private val blocks: @Composable (List<MdBlock>) -> Unit,
    private val inline: @Composable (List<MdInline>, TextStyle, Modifier) -> Unit,
) {
    @Composable fun Default() = default()

    @Composable fun Blocks(children: List<MdBlock>) = blocks(children)

    @Composable
    fun Inline(
        children: List<MdInline>,
        textStyle: TextStyle = style.body,
        modifier: Modifier = Modifier,
    ) = inline(children, textStyle, modifier)
}

/**
 * Inline overrides write into the existing text buffer rather than composing nested text widgets.
 */
class SatteriInlineScope
internal constructor(
    val builder: AnnotatedString.Builder,
    val linkColor: Color,
    val codeBackground: Color,
    private val default: () -> Unit,
    private val children: (List<MdInline>) -> Unit,
) {
    fun Default() = default()

    fun Children(nodes: List<MdInline>) = children(nodes)

    fun append(value: String) {
        builder.append(value)
    }

    fun styled(style: SpanStyle, content: SatteriInlineScope.() -> Unit) {
        builder.withStyle(style) { content(this@SatteriInlineScope) }
    }
}
