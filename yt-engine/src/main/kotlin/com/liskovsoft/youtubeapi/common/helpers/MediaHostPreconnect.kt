package com.liskovsoft.youtubeapi.common.helpers

/** Phones open the connection to the video's server early, with Chromium's network code. The players here do their own. */
object MediaHostPreconnect {
    @JvmStatic fun setEnabled(enabled: Boolean) = Unit
    @JvmStatic fun warmUrl(url: String?) = Unit
    @JvmStatic fun warmUrlEarly(url: String?) = Unit
}
