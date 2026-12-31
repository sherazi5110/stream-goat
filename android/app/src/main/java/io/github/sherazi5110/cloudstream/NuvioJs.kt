package io.github.sherazi5110.cloudstream

import com.eclipsesource.v8.JavaCallback
import com.eclipsesource.v8.V8

/**
 * The JavaScript one Nuvio plugin runs in: the V8 the YouTube section already brings (QuickJS in the computer app).
 * Made, used and closed on one thread; [host] answers everything the script asks of the app (see [NuvioRuntime]).
 */
internal class NuvioJs(host: (op: String, args: String) -> String) : AutoCloseable {
    private val js: V8 = V8.createV8Runtime()
    private var closed = false

    init {
        js.registerJavaMethod(JavaCallback { _, a -> host(a.getString(0), a.getString(1)) }, "__host")
    }

    fun run(script: String) = js.executeVoidScript(script, "nuvio.js", 0)

    /** From any thread: ends a script that is still running, even one stuck in a loop. */
    @Synchronized fun stop() { if (!closed) js.terminateExecution() }

    @Synchronized override fun close() {
        closed = true
        js.release(false)
    }

    companion object {
        const val STACK = 8L shl 20
        fun file(name: String): String = App.context.assets.open("nuvio/$name").bufferedReader().use { it.readText() }
    }
}
