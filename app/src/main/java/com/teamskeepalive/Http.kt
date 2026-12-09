package com.teamskeepalive

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Minimal HTTPS helper on HttpURLConnection, so the app needs no networking library. */
internal object Http {
    const val FORM = "application/x-www-form-urlencoded"
    const val JSON = "application/json"

    data class Response(val code: Int, val body: String) {
        val ok get() = code in 200..299
    }

    fun call(
        url: String,
        method: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        contentType: String? = null,
    ): Response {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.useCaches = false
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                if (contentType != null) c.setRequestProperty("Content-Type", contentType)
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Response(code, text)
        } finally {
            c.disconnect()
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    fun form(vararg pairs: Pair<String, String>): String =
        pairs.joinToString("&") { "${enc(it.first)}=${enc(it.second)}" }
}
