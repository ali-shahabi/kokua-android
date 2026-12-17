package com.alishahabi.kokua.ui

/**
 * First-strong-character direction detection (Unicode bidi algorithm P2/P3).
 * Persian/Arabic/Hebrew letters are strong RTL; Latin letters are strong LTR; digits, emoji,
 * punctuation and markdown symbols are neutral/weak and skipped. This lets every piece of text
 * pick its own direction from its content — no app-wide LTR/RTL switch.
 */
fun isRtlText(text: String): Boolean {
    var i = 0
    while (i < text.length) {
        val ch = text[i]
        // Skip emoji and other supplementary characters (surrogate pairs) entirely.
        if (Character.isHighSurrogate(ch) && i + 1 < text.length && Character.isLowSurrogate(text[i + 1])) {
            i += 2
            continue
        }
        if (Character.isSurrogate(ch)) {
            i++
            continue
        }
        when (Character.getDirectionality(ch)) {
            Character.DIRECTIONALITY_RIGHT_TO_LEFT,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE,
            Character.DIRECTIONALITY_RIGHT_TO_LEFT_ISOLATE -> return true
            Character.DIRECTIONALITY_LEFT_TO_RIGHT,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE,
            Character.DIRECTIONALITY_LEFT_TO_RIGHT_ISOLATE -> return false
            else -> Unit
        }
        i++
    }
    return false
}

/** True when the text contains a Persian/Arabic letter (used to pick a Wikipedia edition, etc.). */
fun hasPersianLetters(text: String): Boolean = text.any { ch ->
    when (Character.UnicodeBlock.of(ch)) {
        Character.UnicodeBlock.ARABIC,
        Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A,
        Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B,
        Character.UnicodeBlock.ARABIC_SUPPLEMENT -> Character.isLetter(ch)
        else -> false
    }
}
