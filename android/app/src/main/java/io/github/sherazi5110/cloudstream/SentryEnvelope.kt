package io.github.sherazi5110.cloudstream

import org.json.JSONArray
import org.json.JSONObject

/** Builds what Sentry's envelope endpoint takes: one event with text attachments (logs, reports). No SDK needed. */
internal object SentryEnvelope {
    data class Dsn(val raw: String, val key: String, val endpoint: String)

    /** "https://KEY@HOST/PROJECT" → where to send and with which (public) key; null for anything else. */
    fun parse(dsn: String): Dsn? {
        val m = Regex("""^(https?)://([^:@/]+)(?::[^@/]*)?@([^/]+)(/.*)?/(\d+)/?$""").find(dsn.trim()) ?: return null
        val (scheme, key, host, path, project) = m.destructured
        return Dsn(dsn.trim(), key, "$scheme://$host$path/api/$project/envelope/")
    }

    fun authHeader(d: Dsn, client: String) = "Sentry sentry_version=7, sentry_key=${d.key}, sentry_client=$client"

    class Attachment(val name: String, val contentType: String, val bytes: ByteArray)

    fun newId(): String = java.util.UUID.randomUUID().toString().replace("-", "")

    /**
     * The event: [message] (the first line shows as its title), [level] (fatal, error, warning, info), [tags] to
     * filter by (platform, version, device…), [fingerprint] to group the same problem from many people.
     */
    fun event(id: String, message: String, level: String, release: String, environment: String,
              tags: Map<String, String>, extra: Map<String, String>, fingerprint: List<String>?): JSONObject = JSONObject().apply {
        put("event_id", id)
        put("timestamp", System.currentTimeMillis() / 1000.0)
        put("platform", "java")
        put("level", level)
        put("logger", "streamgoat")
        put("release", release)
        put("environment", environment)
        put("message", JSONObject().put("formatted", message.take(8000)))
        put("tags", JSONObject(tags.mapValues { it.value.take(200) }))
        put("extra", JSONObject(extra.mapValues { it.value.take(16000) }))
        fingerprint?.let { put("fingerprint", JSONArray(it.map { f -> f.take(200) })) }
    }

    fun envelope(d: Dsn, event: JSONObject, attachments: List<Attachment>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun line(s: String) { out.write(s.toByteArray(Charsets.UTF_8)); out.write('\n'.code) }
        line(JSONObject().put("event_id", event.getString("event_id")).put("dsn", d.raw).toString())
        val body = event.toString().toByteArray(Charsets.UTF_8)
        line(JSONObject().put("type", "event").put("length", body.size).toString())
        out.write(body); out.write('\n'.code)
        attachments.forEach { a ->
            line(JSONObject().put("type", "attachment").put("length", a.bytes.size).put("filename", a.name).put("content_type", a.contentType).toString())
            out.write(a.bytes); out.write('\n'.code)
        }
        return out.toByteArray()
    }
}
