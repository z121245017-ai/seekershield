package studio.novacraft.seekershield.camera

import studio.novacraft.seekershield.domain.SolanaUriParser

/** Used by the single-thread analyzer for one scanner session. */
internal class QrScanGate {
    private var lastText: String? = null
    private var complete = false

    fun shouldEmit(text: String): Boolean {
        if (complete || text == lastText || text.isBlank()) return false
        lastText = text
        // Show the invalid-code feedback once, but keep scanning until a valid target appears.
        complete = SolanaUriParser.parse(text) != null
        return true
    }
}
