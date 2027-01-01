@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package io.github.dxkbroom.lumis.nieve

import kotlin.js.JsAny
import kotlin.js.JsString
import kotlin.js.Promise
import kotlinx.coroutines.await

private val engine by lazy { initialize(parserBase64, queryBase64) }

internal actual suspend fun request(operation: String, language: String, source: String): String {
    require(operation == "highlight" && language == "nieve")
    return captures(engine.await(), source).toString()
}

@Suppress("UNUSED_PARAMETER")
private fun initialize(parser: String, query: String): Promise<JsAny> =
    js(
        """(
      function() {
        return import("web-tree-sitter").then(function(runtime) {
          return runtime.Parser.init().then(function() {
            var bytes = Uint8Array.from(atob(parser), function(c) { return c.charCodeAt(0); });
            return runtime.Language.load(bytes).then(function(grammar) {
              var p = new runtime.Parser();
              p.setLanguage(grammar);
              var queryBytes = Uint8Array.from(atob(query), function(c) { return c.charCodeAt(0); });
              var q = new runtime.Query(grammar, new TextDecoder().decode(queryBytes));
              return { parser: p, query: q };
            });
          });
        });
      }
    )()""",
    )

@Suppress("UNUSED_PARAMETER")
private fun captures(engine: JsAny, source: String): JsString =
    js(
        """(
      function() {
        var tree = engine.parser.parse(source);
        try {
          var spans = engine.query.captures(tree.rootNode).map(function(capture) { return [capture.node.startIndex, capture.node.endIndex, capture.name]; });
          return JSON.stringify({ captures: true, value: spans });
        } finally { tree.delete(); }
      }
    )()""",
    )
