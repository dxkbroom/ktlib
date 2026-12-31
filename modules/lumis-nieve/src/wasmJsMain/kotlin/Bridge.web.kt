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
      async function() {
        const runtime = await import("web-tree-sitter");
        await runtime.Parser.init();
        const bytes = Uint8Array.from(atob(parser), (c) => c.charCodeAt(0));
        const grammar = await runtime.Language.load(bytes);
        const p = new runtime.Parser();
        p.setLanguage(grammar);
        const q = new runtime.Query(grammar, new TextDecoder().decode(Uint8Array.from(atob(query), (c) => c.charCodeAt(0))));
        return { parser: p, query: q };
      }
    )()""",
    )

@Suppress("UNUSED_PARAMETER")
private fun captures(engine: JsAny, source: String): JsString =
    js(
        """(
      function() {
        const tree = engine.parser.parse(source);
        try {
          const spans = engine.query.captures(tree.rootNode).map((capture) => [capture.node.startIndex, capture.node.endIndex, capture.name]);
          return JSON.stringify({ captures: true, value: spans });
        } finally { tree.delete(); }
      }
    )()""",
    )
