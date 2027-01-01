package com.lagradost.cloudstream3.linux

import org.junit.jupiter.api.extension.BeforeAllCallback
import org.junit.jupiter.api.extension.ExtensionContext

/** Every test starts with the extras open, so the pages behind the key are tested too (found through META-INF/services). */
class OpenExtras : BeforeAllCallback {
    override fun beforeAll(context: ExtensionContext) { Extras.forTests = true }
}
