package com.lagradost.cloudstream3.linux

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.function
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * The JavaScript one Nuvio plugin runs in: QuickJS on a computer (V8 in the Android app). Made, used and closed on one
 * thread; [host] answers everything the script asks of the app (see [NuvioRuntime]).
 */
internal class NuvioJs(host: (op: String, args: String) -> String) : AutoCloseable {
    private val js = QuickJs.create(Dispatchers.Unconfined).apply {
        memoryLimit = 256L shl 20
        maxStackSize = STACK - (2L shl 20)
        function("__host") { a -> host(a[0].toString(), a[1].toString()) }
    }

    // Its last value isn't asked for: a function or an object can't be handed over.
    fun run(script: String) { runBlocking(Dispatchers.Unconfined) { js.evaluate<Any?>("$script\n;undefined", "nuvio.js", false) } }

    /** QuickJS can't be interrupted from outside: a script stuck in a loop is left behind on its own quiet thread. */
    fun stop() {}

    override fun close() = js.close()

    companion object {
        const val STACK = 16L shl 20
        fun file(name: String): String = NuvioJs::class.java.getResourceAsStream("/js/nuvio/$name")!!.bufferedReader().use { it.readText() }
    }
}
