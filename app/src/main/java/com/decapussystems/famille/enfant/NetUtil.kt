package com.decapussystems.famille.enfant

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Petit client HTTP minimal (pas de dependance externe type Retrofit/OkHttp,
 * pour garder la compilation la plus simple et la plus rapide possible).
 */
object NetUtil {

    fun postJson(path: String, body: JSONObject, bearerToken: String? = null): Result {
        val conn = (URL(API_BASE + path).openConnection() as HttpURLConnection)
        return try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.setRequestProperty("Content-Type", "application/json")
            if (bearerToken != null) {
                conn.setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            Result(code, text)
        } catch (e: Exception) {
            Result(-1, e.message ?: "Erreur reseau")
        } finally {
            conn.disconnect()
        }
    }

    fun getJson(path: String, bearerToken: String? = null): Result {
        val conn = (URL(API_BASE + path).openConnection() as HttpURLConnection)
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            if (bearerToken != null) {
                conn.setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            Result(code, text)
        } catch (e: Exception) {
            Result(-1, e.message ?: "Erreur reseau")
        } finally {
            conn.disconnect()
        }
    }

    data class Result(val code: Int, val body: String) {
        fun isOk() = code in 200..299
        fun json(): JSONObject? = try { JSONObject(body) } catch (_: Exception) { null }
    }
}
