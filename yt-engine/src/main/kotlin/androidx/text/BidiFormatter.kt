package androidx.core.text

/** Android's marks for right-to-left names inside other text; the desktop's own text layout does that. */
class BidiFormatter private constructor() {
    fun unicodeWrap(s: String?): String? = s
    fun unicodeWrap(s: CharSequence?): CharSequence? = s
    companion object { @JvmStatic fun getInstance() = BidiFormatter() }
}
