package io.github.dxkbroom.uikit

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.dxkbroom.uikit.resources.Res
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.ExperimentalResourceApi

enum class ThemeMode {
    System,
    Light,
    Dark,
}

enum class Appearance {
    Light,
    Dark,
}

enum class ThemeColorRole(val key: String) {
    Surface("surface"),
    Text("text"),
    Hover("hover"),
    Press("pressed"),
    Focus("focus"),
    Muted("muted"),
    Raised("raised"),
    Border("border"),
    Selection("selection"),
    Success("success"),
    Warning("warning"),
    Danger("danger"),
}

@Immutable
data class UIKitMetrics(
    val iconSize: Dp = 20.dp,
    val touchTarget: Dp = 48.dp,
    val cornerRadius: Dp = 8.dp,
    val inlineGap: Dp = 8.dp,
    val contentPadding: Dp = 16.dp,
    val panelWidth: Dp = 280.dp,
    val panelBreakpoint: Dp = 760.dp,
) {
    init {
        require(touchTarget.value.isFinite() && touchTarget >= 44.dp)
        require(iconSize.value.isFinite() && iconSize > 0.dp && iconSize <= touchTarget)
        require(
            listOf(cornerRadius, inlineGap, contentPadding).all {
                it.value.isFinite() && it >= 0.dp
            },
        )
        require(panelWidth.value.isFinite() && panelWidth >= touchTarget)
        require(panelBreakpoint.value.isFinite() && panelBreakpoint > panelWidth)
    }
}

@Immutable
data class UIKitTypography(
    val body: TextStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    val small: TextStyle = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    val title: TextStyle =
        TextStyle(fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    val code: TextStyle =
        TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp),
)

@Immutable
data class UIKitMotion(
    val sidebarDurationMillis: Int = 250,
    val themeRevealDurationMillis: Int = 720,
    val feedbackHoldMillis: Int = 1250,
    val progressDurationMillis: Int = 1050,
) {
    init {
        require(sidebarDurationMillis >= 0)
        require(themeRevealDurationMillis >= 0)
        require(feedbackHoldMillis >= 0)
        require(progressDurationMillis >= 0)
    }
}

/** Seed colors from a theme palette; distinct from derived semantic component colors. */
@Immutable
data class Palette(
    val surface: Color,
    val text: Color,
    val accent: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
) {
    init {
        require(listOf(surface, text, accent, success, warning, danger).all(::isOpaqueColor)) {
            "Palette colors must be specified and opaque"
        }
    }
}

@Immutable
data class Tokens(
    val surface: Color,
    val text: Color,
    val hover: Color,
    val press: Color,
    val focus: Color,
    val muted: Color,
    val raised: Color,
    val border: Color,
    val selection: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val metrics: UIKitMetrics = UIKitMetrics(),
    val typography: UIKitTypography = UIKitTypography(),
    val motion: UIKitMotion = UIKitMotion(),
)

data class ThemeVariant(
    val id: String,
    val label: String,
    val appearance: Appearance,
    val palette: Palette,
    val overrides: Map<ThemeColorRole, Color> = emptyMap(),
) {
    init {
        requireThemeId(id)
        require(label.isNotBlank()) { "A theme variant requires a label" }
        require(overrides.values.all(::isOpaqueColor)) {
            "Theme overrides must be specified and opaque"
        }
    }
}

/** A family may support one or both appearances. Defaults do not depend on list ordering. */
data class ThemeFamily(
    val id: String,
    val label: String,
    val variants: List<ThemeVariant>,
    val defaultLight: String? = variants.singleOrNull { it.appearance == Appearance.Light }?.id,
    val defaultDark: String? = variants.singleOrNull { it.appearance == Appearance.Dark }?.id,
) {
    init {
        requireThemeId(id)
        require(label.isNotBlank()) { "A theme family requires a label" }
        require(variants.isNotEmpty()) { "Theme family $id has no variants" }
        require(variants.map { it.id }.distinct().size == variants.size) {
            "Theme family $id contains duplicate variant IDs"
        }
        validateDefault(Appearance.Light, defaultLight)
        validateDefault(Appearance.Dark, defaultDark)
    }

    fun choices(appearance: Appearance): List<ThemeVariant> = variants.filter {
        it.appearance == appearance
    }

    fun default(appearance: Appearance): ThemeVariant? =
        when (appearance) {
            Appearance.Light -> defaultLight
            Appearance.Dark -> defaultDark
        }?.let { variant(it, appearance) }

    fun variant(id: String, appearance: Appearance): ThemeVariant =
        choices(appearance).firstOrNull { it.id == id }
            ?: throw IllegalArgumentException(
                "Theme family ${this.id} has no $appearance variant $id",
            )

    private fun validateDefault(appearance: Appearance, defaultId: String?) {
        val choices = choices(appearance)
        require(
            if (choices.isEmpty()) defaultId == null
            else defaultId != null && choices.any { it.id == defaultId },
        ) {
            "Theme family $id requires a valid default for $appearance if that appearance is supported"
        }
    }
}

data class ThemeSelection(
    val family: ThemeFamily,
    val light: String?,
    val dark: String?,
) {
    init {
        require(light == null || family.choices(Appearance.Light).any { it.id == light })
        require(dark == null || family.choices(Appearance.Dark).any { it.id == dark })
        require(light != null || dark != null)
    }

    fun variant(appearance: Appearance): ThemeVariant {
        val selected =
            when (appearance) {
                Appearance.Light -> light ?: dark
                Appearance.Dark -> dark ?: light
            }
        return family.variants.single { it.id == selected }
    }

    fun resolve(appearance: Appearance): Tokens = resolveTokens(variant(appearance))
}

enum class CatppuccinDark(val id: String) {
    Frappe("frappe"),
    Macchiato("macchiato"),
    Mocha("mocha"),
}

enum class TokyoNightDark(val id: String) {
    Storm("storm"),
    Moon("moon"),
    Night("night"),
}

enum class GruvboxContrast(val id: String) {
    Soft("soft"),
    Medium("medium"),
    Hard("hard"),
}

/** Resource-independent catalog; custom themes use the same definitions and resolver. */
class ThemeCatalog(families: List<ThemeFamily>) {
    val families: List<ThemeFamily> = families.toList()
    private val byId = this.families.associateBy { it.id }

    init {
        require(this.families.isNotEmpty()) { "A theme catalog cannot be empty" }
        require(byId.size == this.families.size) { "Duplicate theme family IDs" }
    }

    fun family(id: String): ThemeFamily =
        byId[id] ?: throw IllegalArgumentException("Unknown theme family $id")

    fun default(id: String): ThemeSelection =
        family(id).let {
            ThemeSelection(it, it.defaultLight, it.defaultDark)
        }

    fun catppuccin(dark: CatppuccinDark = CatppuccinDark.Mocha): ThemeSelection =
        ThemeSelection(family("catppuccin"), "latte", dark.id)

    fun tokyoNight(dark: TokyoNightDark = TokyoNightDark.Night): ThemeSelection =
        ThemeSelection(family("tokyo-night"), "day", dark.id)

    fun gruvbox(
        light: GruvboxContrast = GruvboxContrast.Medium,
        dark: GruvboxContrast = GruvboxContrast.Medium,
    ): ThemeSelection = ThemeSelection(family("gruvbox"), "light-${light.id}", "dark-${dark.id}")

    fun withFamily(family: ThemeFamily): ThemeCatalog = ThemeCatalog(families + family)
}

private val ThemeId = Regex("[a-z0-9]+(?:-[a-z0-9]+)*")
private val HexColor = Regex("#[0-9a-fA-F]{6}")

private fun requireThemeId(id: String) {
    require(ThemeId.matches(id)) { "Invalid theme ID: $id" }
}

private fun isOpaqueColor(color: Color): Boolean = color != Color.Unspecified && color.alpha == 1f

internal fun contrastRatio(a: Color, b: Color): Float {
    val low = minOf(a.luminance(), b.luminance())
    val high = maxOf(a.luminance(), b.luminance())
    return (high + 0.05f) / (low + 0.05f)
}

private fun minimumContrast(color: Color, backgrounds: List<Color>): Float = backgrounds.minOf {
    contrastRatio(color, it)
}

private fun readableColor(
    seed: Color,
    backgrounds: List<Color>,
    minimum: Float,
): Color {
    if (minimumContrast(seed, backgrounds) >= minimum) return seed
    for (i in 1..100) {
        for (target in listOf(Color.Black, Color.White)) {
            val candidate = lerp(seed, target, i / 100f)
            if (minimumContrast(candidate, backgrounds) >= minimum) return candidate
        }
    }
    throw IllegalArgumentException(
        "Theme surface combination cannot provide readable foreground colors",
    )
}

private fun accessibleMuted(surface: Color, text: Color, backgrounds: List<Color>): Color {
    var candidate = text
    for (i in 1..20) {
        val next = lerp(text, surface, i / 20f)
        if (minimumContrast(next, backgrounds) < 4.5f) break
        candidate = next
    }
    return candidate
}

/**
 * Resolve semantic colors from the seed. Foregrounds are adjusted when needed to retain readable
 * contrast; explicit overrides must satisfy their role's contrast requirement.
 */
fun resolveTokens(variant: ThemeVariant): Tokens {
    val palette = variant.palette
    fun tone(role: ThemeColorRole, default: Color): Color = variant.overrides[role] ?: default
    val surface = tone(ThemeColorRole.Surface, palette.surface)
    val seedText = tone(ThemeColorRole.Text, palette.text)
    val hover = tone(ThemeColorRole.Hover, lerp(surface, seedText, 0.09f))
    val press = tone(ThemeColorRole.Press, lerp(surface, seedText, 0.16f))
    val raised = tone(ThemeColorRole.Raised, lerp(surface, seedText, 0.045f))
    val selection = tone(ThemeColorRole.Selection, lerp(surface, palette.accent, 0.20f))
    val backgrounds = listOf(surface, raised, hover, press, selection)
    fun foreground(role: ThemeColorRole, seed: Color, minimum: Float): Color {
        val override = variant.overrides[role]
        if (override != null) {
            require(minimumContrast(override, backgrounds) >= minimum) {
                "Theme variant ${variant.id}: override ${role.key} does not meet $minimum:1 contrast"
            }
            return override
        }
        return readableColor(seed, backgrounds, minimum)
    }
    val text = foreground(ThemeColorRole.Text, seedText, 4.5f)
    return Tokens(
        surface = surface,
        text = text,
        hover = hover,
        press = press,
        focus = foreground(ThemeColorRole.Focus, palette.accent, 3f),
        muted = foreground(ThemeColorRole.Muted, accessibleMuted(surface, text, backgrounds), 4.5f),
        raised = raised,
        border = tone(ThemeColorRole.Border, lerp(surface, seedText, 0.20f)),
        selection = selection,
        success = foreground(ThemeColorRole.Success, palette.success, 4.5f),
        warning = foreground(ThemeColorRole.Warning, palette.warning, 4.5f),
        danger = foreground(ThemeColorRole.Danger, palette.danger, 4.5f),
    )
}

private fun parseColor(value: String): Color {
    require(HexColor.matches(value)) { "Expected an opaque #RRGGBB color, got $value" }
    return Color(0xff000000L or value.drop(1).toLong(16))
}

private fun JsonObject.fields(required: Set<String>, optional: Set<String> = emptySet()) {
    require(keys.containsAll(required)) { "Missing theme properties: ${required - keys}" }
    require(keys.all { it in required || it in optional }) {
        "Unknown theme properties: ${keys - required - optional}"
    }
}

private fun JsonObject.string(key: String): String {
    val entry = get(key)
    require(entry is JsonPrimitive && entry.isString) { "Theme property $key must be a string" }
    return entry.content
}

private fun JsonObject.optionalString(key: String): String? =
    when (get(key)) {
        null,
        JsonNull -> null
        else -> string(key)
    }

private fun JsonObject.objectValue(key: String): JsonObject {
    val entry = get(key)
    require(entry is JsonObject) { "Theme property $key must be an object" }
    return entry
}

private fun parseVariant(obj: JsonObject): ThemeVariant {
    obj.fields(setOf("id", "label", "appearance", "palette"), setOf("overrides"))
    val palette = obj.objectValue("palette")
    palette.fields(setOf("surface", "text", "accent", "success", "warning", "danger"))
    val overrides =
        if ("overrides" in obj) {
            obj.objectValue("overrides")
                .map { (key, element) ->
                    val role =
                        ThemeColorRole.entries.firstOrNull { it.key == key }
                            ?: throw IllegalArgumentException("Unknown theme override $key")
                    require(element is JsonPrimitive && element.isString) {
                        "Theme override $key must be a color string"
                    }
                    role to parseColor(element.content)
                }
                .toMap()
        } else {
            emptyMap()
        }
    return ThemeVariant(
            id = obj.string("id"),
            label = obj.string("label"),
            appearance = Appearance.valueOf(obj.string("appearance")),
            palette =
                Palette(
                    surface = parseColor(palette.string("surface")),
                    text = parseColor(palette.string("text")),
                    accent = parseColor(palette.string("accent")),
                    success = parseColor(palette.string("success")),
                    warning = parseColor(palette.string("warning")),
                    danger = parseColor(palette.string("danger")),
                ),
            overrides = overrides,
        )
        .also { resolveTokens(it) }
}

/** Import one JSON theme definition using the same validation and semantics as bundled themes. */
fun parseTheme(json: String): ThemeFamily {
    val obj = Json.parseToJsonElement(json)
    require(obj is JsonObject) { "A theme definition must be an object" }
    obj.fields(setOf("id", "label", "variants"), setOf("defaultLight", "defaultDark"))
    val array = obj.getValue("variants")
    require(array is JsonArray) { "Theme variants must be an array" }
    val variants = array.map {
        require(it is JsonObject) { "A theme variant must be an object" }
        parseVariant(it)
    }
    fun default(appearance: Appearance, key: String): String? =
        if (key in obj) obj.optionalString(key)
        else variants.singleOrNull { it.appearance == appearance }?.id
    return ThemeFamily(
        id = obj.string("id"),
        label = obj.string("label"),
        variants = variants,
        defaultLight = default(Appearance.Light, "defaultLight"),
        defaultDark = default(Appearance.Dark, "defaultDark"),
    )
}

private val BuiltinThemeIds =
    listOf("chatgpt", "opencode", "vercel", "catppuccin", "tokyo-night", "gruvbox")

/** Loads bundled JSON resources without blocking composition or performing global I/O. */
@OptIn(ExperimentalResourceApi::class)
suspend fun loadBuiltinThemes(): ThemeCatalog =
    ThemeCatalog(
        BuiltinThemeIds.map { id ->
            parseTheme(
                    Res.readBytes("files/themes/$id.json")
                        .decodeToString(throwOnInvalidSequence = true),
                )
                .also { require(it.id == id) { "Bundled theme ID ${it.id} does not match $id" } }
        },
    )

/** A synchronous neutral theme, including a dark option for loading surfaces. */
object UIKitDefaults {
    val light: Tokens =
        resolveTokens(
            ThemeVariant(
                id = "light",
                label = "Neutral light",
                appearance = Appearance.Light,
                palette =
                    Palette(
                        Color(0xFFFFFFFF),
                        Color(0xFF202020),
                        Color(0xFF3159D2),
                        Color(0xFF16784E),
                        Color(0xFF925900),
                        Color(0xFFB3261E),
                    ),
            ),
        )

    val dark: Tokens =
        resolveTokens(
            ThemeVariant(
                id = "dark",
                label = "Neutral dark",
                appearance = Appearance.Dark,
                palette =
                    Palette(
                        Color(0xFF212121),
                        Color(0xFFECECEC),
                        Color(0xFFB3C7FF),
                        Color(0xFF76C890),
                        Color(0xFFE8AD5B),
                        Color(0xFFFF8A80),
                    ),
            ),
        )
}

val LocalUIKitTheme = compositionLocalOf { UIKitDefaults.light }

/** False when an independent consumer has not explicitly provided a UIKit theme. */
val LocalUIKitThemeProvided = compositionLocalOf { false }

@Composable
fun UIKitTheme(
    tokens: Tokens,
    iconButtonStyle: IconButtonStyle = IconButtonStyle {},
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalUIKitTheme provides tokens,
        LocalUIKitThemeProvided provides true,
        LocalIconButtonStyle provides iconButtonStyle,
        content = content,
    )
}

@Composable
fun UIKitTheme(
    theme: ThemeSelection,
    mode: ThemeMode = ThemeMode.System,
    iconButtonStyle: IconButtonStyle = IconButtonStyle {},
    content: @Composable () -> Unit,
) {
    val appearance =
        when (mode) {
            ThemeMode.System -> if (isSystemInDarkTheme()) Appearance.Dark else Appearance.Light
            ThemeMode.Light -> Appearance.Light
            ThemeMode.Dark -> Appearance.Dark
        }
    val tokens = remember(theme, appearance) { theme.resolve(appearance) }
    UIKitTheme(tokens, iconButtonStyle, content)
}
