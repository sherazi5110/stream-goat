package com.lagradost.cloudstream3.linux

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Extensions read android.os.Build as Java static fields (#153: NetMirror, Eclipsia… didn't load without them). */
class AndroidBuildShimTest {
    private fun static(cls: String, field: String) = Class.forName(cls).getField(field).let {
        assertTrue(java.lang.reflect.Modifier.isStatic(it.modifiers), "$cls.$field must be static")
        it.get(null)
    }

    @Test
    fun versionFieldsAreStatic() {
        assertEquals(34, static("android.os.Build\$VERSION", "SDK_INT"))
        assertEquals("14", static("android.os.Build\$VERSION", "RELEASE"))
        assertTrue((static("android.os.Build", "MODEL") as String).isNotBlank())
        assertTrue((static("android.os.Build", "SUPPORTED_ABIS") as Array<*>).isNotEmpty())
        assertEquals(26, static("android.os.Build\$VERSION_CODES", "O"))
    }
}
