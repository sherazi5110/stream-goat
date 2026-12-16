package io.github.sherazi5110.cloudstream

import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.net.ServerSocket

/**
 * AI translation against a stand-in for an OpenAI-compatible service (as Groq, OpenRouter, Mistral, Cerebras and Ollama
 * answer): no model typed, a model it doesn't have, and a model that refuses "answer as JSON" all still translate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class AiServicesTest {
    private lateinit var server: ServerSocket
    private val asked = mutableListOf<String>()
    /** Models that refuse response_format (as some OpenRouter and Ollama models do). */
    private val noJson = setOf("gemma-3-27b-it:free")

    @Before fun setUp() {
        App::class.java.getDeclaredField("context").apply { isAccessible = true }.set(App, RuntimeEnvironment.getApplication())
        server = ServerSocket(0, 50, java.net.InetAddress.getByName("127.0.0.1"))
        Thread {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { c ->
                    val input = c.getInputStream().buffered()
                    fun line() = generateSequence { input.read().takeIf { it >= 0 } }.takeWhile { it != '\n'.code }.map { it.toChar() }.joinToString("").trimEnd('\r')
                    val path = line().split(" ").getOrNull(1).orEmpty()
                    var length = 0
                    while (true) { val h = line(); if (h.isEmpty()) break; if (h.startsWith("content-length:", true)) length = h.substringAfter(':').trim().toInt() }
                    val body = String(ByteArray(length).also { var n = 0; while (n < length) n += input.read(it, n, length - n) })
                    val (code, out) = answer(path, body)
                    val bytes = out.toByteArray()
                    c.getOutputStream().apply { write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(bytes); flush() }
                }
            }
        }.apply { isDaemon = true }.start()
        AiTranslator.provider = AiTranslator.Provider.OPENAI
        AiTranslator.baseUrl = "http://127.0.0.1:${server.localPort}/v1"
        AiTranslator.apiKey = "test-key"
    }

    private fun answer(path: String, body: String): Pair<Int, String> {
        if (path.endsWith("/models")) return 200 to """{"data":[{"id":"whisper-large-v3"},{"id":"text-embedding-3"},{"id":"gemma-3-27b-it:free"},{"id":"llama-3.3-70b-versatile"}]}"""
        val req = JSONObject(body)
        val model = req.getString("model"); asked += model + (if (req.has("response_format")) "+json" else "")
        return when {
            model !in setOf("llama-3.3-70b-versatile", "gemma-3-27b-it:free") -> 404 to """{"error":{"message":"The model `$model` does not exist"}}"""
            model in noJson && req.has("response_format") -> 400 to """{"error":{"message":"response_format json_object is not supported by this model"}}"""
            else -> {
                val lines = JSONArray(req.getJSONArray("messages").getJSONObject(1).getString("content"))
                val out = JSONArray((0 until lines.length()).map { "ES: " + lines.getString(it) })
                200 to JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", JSONObject().put("lines", out).toString())))).toString()
            }
        }
    }

    @After fun tearDown() { server.close() }

    @Test fun noModelTypedPicksAGoodOneFromTheList() {
        AiTranslator.model = ""
        assertEquals(listOf("ES: Hi", "ES: Bye"), AiTranslator.translate(listOf("Hi", "Bye"), "Spanish"))
        assertEquals("llama-3.3-70b-versatile+json", asked.last())
    }

    @Test fun aModelTheServiceDoesntHaveIsReplaced() {
        AiTranslator.model = "gpt-9-ultra"
        assertEquals(listOf("ES: Hi"), AiTranslator.translate(listOf("Hi"), "Spanish"))
        assertEquals(listOf("gpt-9-ultra+json", "llama-3.3-70b-versatile+json"), asked)
    }

    @Test fun aModelThatRefusesJsonModeIsAskedWithoutIt() {
        AiTranslator.model = "gemma-3-27b-it:free"
        assertEquals(listOf("ES: Hi"), AiTranslator.translate(listOf("Hi"), "Spanish"))
        assertEquals(listOf("gemma-3-27b-it:free+json", "gemma-3-27b-it:free"), asked)
    }

    @Test fun openRouterPrefersFreeModels() {
        assertEquals("meta-llama/llama-3.3-70b-instruct:free", OpenAiCompat.pickChat(listOf("openai/gpt-4o-mini", "meta-llama/llama-3.3-70b-instruct:free", "openai/whisper-1"), "https://openrouter.ai/api/v1"))
        assertEquals("whisper-large-v3", OpenAiCompat.pickSpeech(listOf("llama-3.3-70b", "whisper-large-v3", "whisper-large-v3-turbo")))
    }
}
