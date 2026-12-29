package io.github.dxkbroom.satteri

import io.github.dxkbroom.satteri.internal.WireWriter

/** Conversion options supported by the upstream MDAST-to-HAST converter. */
public class ConversionOptions {
    public var clobberPrefix: String = "user-content-"
    public var footnoteLabel: String = "Footnotes"
    public var footnoteBackContent: String = "↩"
    public var footnoteBackLabel: String = "Back to reference {reference}"

    internal fun encode(): ByteArray =
        WireWriter()
            .apply {
                string(clobberPrefix)
                string(footnoteLabel)
                string(footnoteBackContent)
                string(footnoteBackLabel)
            }
            .result()
}
