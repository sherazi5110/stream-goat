package com.eclipsesource.v8

import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.QuickJsException
import com.dokar.quickjs.binding.function
import com.dokar.quickjs.evaluate
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/** A script failed. */
open class V8ScriptExecutionException(message: String?, cause: Throwable? = null) : RuntimeException(message, cause)

/** The script gave no text back. */
class V8ResultUndefined(message: String) : RuntimeException(message)

fun interface JavaVoidCallback { fun invoke(receiver: Any?, parameters: List<Any?>?) }

/** The phone's V8 is used by one thread at a time; so is this. */
class V8Locker {
    private val lock = java.util.concurrent.locks.ReentrantLock()
    fun acquire() = lock.lock()
    fun release() { if (lock.isHeldByCurrentThread) lock.unlock() }
}

/**
 * The JavaScript the engine runs: V8 on phones, QuickJS on a computer, behind the few calls the engine makes. YouTube's
 * player code nests deeply, so the scripts have a thread of their own with a large stack.
 */
class V8 private constructor() {
    private val thread = Executors.newSingleThreadExecutor { r -> Thread(null, r, "yt-js", STACK).apply { isDaemon = true } }
    private val dispatcher = thread.asCoroutineDispatcher()
    private val js: QuickJs = runBlocking(dispatcher) { QuickJs.create(dispatcher).apply { maxStackSize = STACK - (4L shl 20) } }
    val locker = V8Locker()

    private fun <T> run(block: suspend () -> T): T = try {
        runBlocking { withContext(dispatcher) { block() } }
    } catch (e: QuickJsException) {
        throw V8ScriptExecutionException(e.message, e)
    }

    fun executeStringScript(script: String): String =
        run { js.evaluate<Any?>(script) }?.takeIf { it != Unit }?.toString() ?: throw V8ResultUndefined("The script gave no text")

    // Its last value isn't asked for: a function or an object can't be handed over.
    fun executeVoidScript(script: String) { run { js.evaluate<Any?>("$script\n;undefined") } }

    fun executeJSFunction(name: String): Any? = run { js.evaluate<Any?>("$name()") }

    fun registerJavaMethod(callback: JavaVoidCallback, name: String) {
        run { js.function(name) { args -> callback.invoke(null, args.toList()); null } }
    }

    fun release(reportMemoryLeaks: Boolean = false) { run { js.close() }; thread.shutdown() }

    companion object {
        private const val STACK = 64L shl 20
        @JvmStatic fun createV8Runtime() = V8()
    }
}
