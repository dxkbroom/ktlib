// Ktor 3.6.3's only dynamic import is "ws", the Node WebSocket fallback.
// Resolve that declared package explicitly instead of creating an empty
// recursive context from the generated Kotlin/Wasm JavaScript directory.
// In a browser, ws resolves to its browser export; Ktor uses native WebSocket.
config.plugins.push(
  new (require("webpack").ContextReplacementPlugin)(
    /[/\\]ktlib-examples-satteri-playground(?:-test)?[/\\]kotlin$/,
    require("path").resolve(__dirname, "kotlin"),
    { ws: "ws" },
  ),
);
