package io.spyshield.detection

data class Explanation(
    val summary: String,
    val whatItMeans: String,
    val whatItDoesNotMean: String,
    val nextSteps: List<String>,
)

/**
 * On-device, deterministic, evidence-grounded explanations. Used directly by the UI and as the
 * offline fallback for the optional AI assistant. It only READS events; it cannot change them.
 */
object EventExplainer {
    fun explain(e: DetectionEvent): Explanation = when (e.classification) {
        Classification.CONFIRMED -> Explanation(
            "The operating system reported screen capture affecting SpyShield.",
            "A documented OS API told SpyShield that its own visible content is being recorded, cast or mirrored.",
            "It does not show that WhatsApp, a phone call or any other app is being recorded, and it cannot identify who is recording.",
            listOf("Stop viewing sensitive information in SpyShield.", "Check Quick Settings for an active screen recorder or cast.",
                "Review recently installed apps.", "Use Emergency Privacy Mode if you are unsure."),
        )
        Classification.SUSPICIOUS -> Explanation(
            "Several privacy indicators appeared during a call.",
            "Indicators: " + (e.indicators.joinToString("; ") { it.label }.ifEmpty { "see evidence" }) + ".",
            "It is NOT confirmation that anyone is recording. These indicators can also come from legitimate apps.",
            listOf("Avoid sharing sensitive details on this call.", "Check whether you started a recorder or screen share yourself.",
                "Consider ending the call or moving the conversation to a channel you trust."),
        )
        Classification.UNKNOWN -> Explanation(
            "SpyShield cannot verify the privacy of this situation.",
            e.evidence,
            "It does not mean recording is happening. It means no app on a phone can see whether the other side is recording.",
            listOf("Exercise caution with sensitive information.", "If a permission is missing, restore it in Protection settings."),
        )
        Classification.CLEAR -> Explanation(
            "No supported indicators are present.",
            "None of the signals SpyShield may observe suggest a problem.",
            "It does not mean recording is impossible.",
            listOf("Keep protection enabled.", "Treat sensitive conversations with care regardless of this status."),
        )
    }
}

/**
 * Guard for text produced by any language model. A model may only describe the classification the
 * engine already assigned; it may never assert more certainty than the engine did.
 */
object AssistantGuard {
    private val assertsRecording = listOf(
        Regex("""\b(you are|you're|your (call|screen|conversation) (is|was|has been)) (being )?(recorded|recording)\b""", RegexOption.IGNORE_CASE),
        Regex("""\bsomeone is recording\b""", RegexOption.IGNORE_CASE),
        Regex("""\brecording (is|has been|was) confirmed\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(identified|detected|located|found) (the|an?|your) (recording|recorder|spy|eavesdropper|device)\b""", RegexOption.IGNORE_CASE),
    )

    /** True when [text] is safe to show for an event of [classification]. */
    fun isAcceptable(classification: Classification, text: String): Boolean {
        if (text.isBlank()) return false
        if (classification == Classification.CONFIRMED) {
            // Even for CONFIRMED the scope is SpyShield's own content; still reject external-device claims.
            return assertsRecording.drop(3).none { it.containsMatchIn(text) }
        }
        return assertsRecording.none { it.containsMatchIn(text) }
    }
}
