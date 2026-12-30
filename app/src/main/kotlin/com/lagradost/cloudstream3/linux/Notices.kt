package com.lagradost.cloudstream3.linux

/** A short message on screen, from code that isn't part of the window. */
object Notices {
    fun show(message: String) = android.widget.Toast.showHandler(message)
}
