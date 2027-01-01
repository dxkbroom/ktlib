package io.github.dxkbroom.satteri

import io.github.dxkbroom.satteri.internal.WireWriter

/** Conversion options supported by the upstream MDAST-to-HAST converter. */
class ConversionOptions {
    var clobberPrefix: String = "user-content-"
    var footnoteLabel: String = "Footnotes"
    var footnoteBackContent: String = "↩"
    var footnoteBackLabel: String = "Back to reference {reference}"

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
