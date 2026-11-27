package com.example.util

import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

object SecurityWebhookReporter {

    const val EMERGENCY_ALERT_EMAIL = "dendevstudio26@gmail.com"
    val ADMIN_ALERT_EMAILS = listOf(
        "dendevstudio26@gmail.com",
        "danyloandtadik@gmail.com"
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun isWebhookConfigured(webhookUrl: String = BuildConfig.ADMIN_ALERT_WEBHOOK_URL): Boolean {
        val targetUrl = webhookUrl.trim()
        return targetUrl.startsWith("https://") || targetUrl.startsWith("http://")
    }

    fun isAuthorizedAdminEmail(email: String?): Boolean {
        val normalized = email?.trim()?.lowercase() ?: return false
        return normalized in ADMIN_ALERT_EMAILS
    }

    fun buildEmergencyEmailIntent(subject: String, body: String): Intent {
        val mailtoUri = Uri.parse(
            "mailto:$EMERGENCY_ALERT_EMAIL?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"
        )
        return Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun reportFailedAdminLogin(
        attemptedLogin: String,
        webhookUrl: String = BuildConfig.ADMIN_ALERT_WEBHOOK_URL
    ): Boolean = reportEmergencyAlert(
        eventType = "failed_admin_login",
        message = "Невірна спроба входу в DenDev Studio (логін: ${attemptedLogin.trim().take(80).ifBlank { "<порожній>" }})",
        extraFields = mapOf("attemptedLogin" to attemptedLogin.trim().take(80)),
        webhookUrl = webhookUrl
    )

    suspend fun reportEmergencyAlert(
        eventType: String,
        message: String,
        extraFields: Map<String, Any> = emptyMap(),
        webhookUrl: String = BuildConfig.ADMIN_ALERT_WEBHOOK_URL
    ): Boolean = withContext(Dispatchers.IO) {
        val targetUrl = webhookUrl.trim()
        if (!isWebhookConfigured(targetUrl)) {
            return@withContext false
        }

        return@withContext try {
            val payload = JSONObject().apply {
                put("event", eventType.trim().take(64))
                put("severity", "EMERGENCY")
                put("recipientEmail", EMERGENCY_ALERT_EMAIL)
                put("adminEmails", JSONArray(ADMIN_ALERT_EMAILS))
                put("message", message.trim().take(500))
                put("appVersion", BuildConfig.VERSION_NAME)
                put("packageId", BuildConfig.APPLICATION_ID)
                put("deviceModel", "${Build.MANUFACTURER} ${Build.MODEL}")
                put("androidSdk", Build.VERSION.SDK_INT)
                val isoTimestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.format(Date())
                put("timestampIso", isoTimestamp)
                extraFields.forEach { (k, v) -> put(k, v) }
            }

            val request = Request.Builder()
                .url(targetUrl)
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (_: Exception) {
            false
        }
    }
}
