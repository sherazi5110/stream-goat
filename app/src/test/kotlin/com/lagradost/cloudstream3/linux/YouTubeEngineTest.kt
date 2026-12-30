package com.lagradost.cloudstream3.linux

import com.eclipsesource.v8.V8
import com.lagradost.cloudstream3.linux.yt.Yt
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** YouTube's engine, made for phones, on a computer. */
class YouTubeEngineTest {
    @Test fun `the engine starts and says nobody is signed in`() {
        Platform.init()
        Yt.init()
        assertEquals(false, Yt.signedIn)
        Yt.service.contentService; Yt.service.mediaItemService; Yt.service.commentsService; Yt.service.signInService
    }

    @Test fun `the engine's scripts run`() {
        val v8 = V8.createV8Runtime()
        assertEquals("6", v8.executeStringScript("[1,2,3].reduce((a, b) => a + b, 0)"))
        for (name in listOf("polyfill.js", "meriyah-6.1.4.min.js", "astring-1.9.0.min.js", "yt.solver.core.js", "newtube.memo.js"))
            v8.executeVoidScript(V8::class.java.getResource("/assets/nsigsolver/$name")!!.readText())
        assertEquals("object object function", v8.executeStringScript("typeof meriyah + ' ' + typeof astring + ' ' + typeof jsc"))
    }
}
