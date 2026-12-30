package com.liskovsoft.youtubeapi.app.potokennp2.generators

import android.content.Context
import com.liskovsoft.youtubeapi.app.potokennp2.core.BadWebViewException
import com.liskovsoft.youtubeapi.app.potokennp2.core.PoTokenGenerator

/** Phones prove themselves to YouTube with a hidden web page. A computer has none: the engine uses the clients that don't ask. */
internal object PoTokenWebView : PoTokenGenerator.Factory {
    override fun newPoTokenGenerator(context: Context): PoTokenGenerator = throw BadWebViewException("No web view on a computer")
}

internal object PoTokenWebView4 : PoTokenGenerator.Factory by PoTokenWebView
