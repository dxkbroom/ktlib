package io.github.dxkbroom.examples.uikit.gallery

import io.github.dxkbroom.uikit.Appearance
import io.github.dxkbroom.uikit.ThemeCatalog
import io.github.dxkbroom.uikit.ThemeSelection

/** Saved IDs may refer to a theme definition from an older version of the gallery. */
internal fun restoredTheme(
    catalog: ThemeCatalog,
    family: String,
    light: String?,
    dark: String?,
): ThemeSelection {
    val selected =
        catalog.families.firstOrNull { it.id == family }
            ?: catalog.families.firstOrNull { it.id == "chatgpt" }
            ?: catalog.families.first()
    val defaults = catalog.default(selected.id)
    if (selected.id != family) return defaults
    return defaults.copy(
        light =
            light?.takeIf { id -> selected.choices(Appearance.Light).any { it.id == id } }
                ?: defaults.light,
        dark =
            dark?.takeIf { id -> selected.choices(Appearance.Dark).any { it.id == id } }
                ?: defaults.dark,
    )
}
