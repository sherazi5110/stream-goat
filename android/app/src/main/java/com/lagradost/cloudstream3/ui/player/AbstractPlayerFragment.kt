package com.lagradost.cloudstream3.ui.player

/**
 * Stand-ins for the official app's player screens. Stream Goat has its own player, so none of these is ever shown;
 * they exist because some extensions check for them (NordicBytes watches screens with `is AbstractPlayerFragment`,
 * issue #108), and a missing class made that check close the app.
 */
abstract class AbstractPlayerFragment<T> : androidx.fragment.app.Fragment()

open class FullScreenPlayer : AbstractPlayerFragment<Any>()

open class GeneratorPlayer : FullScreenPlayer()
