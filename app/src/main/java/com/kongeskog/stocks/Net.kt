package com.kongeskog.stocks

import android.util.Log
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A reply the provider refused. No connection at all is a plain IOException instead. */
class ApiError(val code: Int, message: String) : Exception(message)

object Http {
    /** Blocking GET. One log line per request, without the query, so request counts can be checked. */
    fun get(url: String, headers: Map<String, String> = emptyMap()): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        try {
            val code = c.responseCode
            Log.i("Stocks", "GET ${c.url.host}${c.url.path} $code")
            if (code !in 200..299) throw ApiError(code, messageFor(code))
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    private fun messageFor(code: Int) = when (code) {
        401, 403 -> ui(R.string.error_api_key)
        429 -> ui(R.string.error_rate_limit)
        in 500..599 -> ui(R.string.error_unavailable)
        else -> ui(R.string.error_refused, code)
    }
}

fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
