@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.dxkbroom.lumis

import kotlin.js.JsAny
import kotlin.js.JsString
import kotlin.js.Promise
import kotlinx.coroutines.await

private fun createHighlighter(): Promise<JsAny> =
    js(
        """import("@lumis-sh/lumis").then(function(module) { return module.createHighlighter(); })""",
    )

private val highlighter by lazy { createHighlighter() }

internal actual suspend fun request(operation: String, language: String, source: String): String =
    requestPromise(highlighter.await(), operation, language, source).await().toString()

@Suppress("UNUSED_PARAMETER")
private fun requestPromise(
    highlighter: JsAny,
    operation: String,
    language: String,
    source: String,
): Promise<JsString> =
    js(
        """(
      function() {
        function grammar(id) {
          switch (id) {
            case "bash": return import("@lumis-sh/wasm-bash");
case "blood": return import("@lumis-sh/wasm-blood");
case "css": return import("@lumis-sh/wasm-css");
case "go": return import("@lumis-sh/wasm-go");
case "html": return import("@lumis-sh/wasm-html");
case "java": return import("@lumis-sh/wasm-java");
case "javascript": return import("@lumis-sh/wasm-javascript");
case "json": return import("@lumis-sh/wasm-json");
case "kotlin": return import("@lumis-sh/wasm-kotlin");
case "lua": return import("@lumis-sh/wasm-lua");
case "markdown": return import("@lumis-sh/wasm-markdown");
case "python": return import("@lumis-sh/wasm-python");
case "rust": return import("@lumis-sh/wasm-rust");
case "toml": return import("@lumis-sh/wasm-toml");
case "tsx": return import("@lumis-sh/wasm-tsx");
case "typescript": return import("@lumis-sh/wasm-typescript");
case "yaml": return import("@lumis-sh/wasm-yaml");
            default: return Promise.reject(new Error("Unknown language: " + id));
          }
        }
        function theme(id) {
          switch (id) {
            case "github_dark": return import("@lumis-sh/themes/github_dark");
case "github_light": return import("@lumis-sh/themes/github_light");
case "catppuccin_latte": return import("@lumis-sh/themes/catppuccin_latte");
case "catppuccin_frappe": return import("@lumis-sh/themes/catppuccin_frappe");
case "catppuccin_macchiato": return import("@lumis-sh/themes/catppuccin_macchiato");
case "catppuccin_mocha": return import("@lumis-sh/themes/catppuccin_mocha");
case "tokyonight_day": return import("@lumis-sh/themes/tokyonight_day");
case "tokyonight_moon": return import("@lumis-sh/themes/tokyonight_moon");
case "tokyonight_night": return import("@lumis-sh/themes/tokyonight_night");
case "tokyonight_storm": return import("@lumis-sh/themes/tokyonight_storm");
case "gruvbox_dark": return import("@lumis-sh/themes/gruvbox_dark");
case "gruvbox_dark_hard": return import("@lumis-sh/themes/gruvbox_dark_hard");
case "gruvbox_dark_soft": return import("@lumis-sh/themes/gruvbox_dark_soft");
case "gruvbox_light": return import("@lumis-sh/themes/gruvbox_light");
case "gruvbox_light_hard": return import("@lumis-sh/themes/gruvbox_light_hard");
case "gruvbox_light_soft": return import("@lumis-sh/themes/gruvbox_light_soft");
            default: return Promise.reject(new Error("Unknown theme: " + id));
          }
        }
        if (operation === "theme") {
          return theme(language).then(function(mod) { return JSON.stringify({value: mod.default}); });
        }
        return grammar(language).then(function(mod) {
          return highlighter.loadLanguage(mod.default).then(function() {
            var tokens = [];
            highlighter.highlightIter(source, mod.default, undefined, function(text, id, range, scope) {
              tokens.push([range.start, range.end, id, scope || ""]);
            });
            return JSON.stringify({value: tokens});
          });
        });
      }
    )()""",
    )
