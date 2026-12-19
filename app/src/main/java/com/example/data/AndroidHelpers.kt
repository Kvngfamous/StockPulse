package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object AndroidHelpers {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun triggerSaleVibration(context: Context) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(70, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(70)
                }
            }
        }
    }

    fun openUrl(context: Context, url: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun shareText(context: Context, title: String, text: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(sendIntent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun printRawBt(context: Context, lines: List<ReceiptLine>): Boolean {
        val escPos = FormatUtils.buildEscPosBytes(lines)
        val b64 = Base64.encodeToString(escPos, Base64.NO_WRAP)
        return openUrl(context, "rawbt:base64,$b64")
    }

    fun printThermalReceipt(context: Context, jobName: String, receiptText: String) {
        val webView = WebView(context)
        val escaped = receiptText
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        val html = """
            <!DOCTYPE html>
            <html><head><meta charset="utf-8"/>
            <style>
            body { font-family: monospace; font-size: 11px; margin: 4mm; white-space: pre-wrap; color: #000; }
            </style></head><body>$escaped</body></html>
        """.trimIndent()
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
            override fun onPageFinished(view: WebView?, url: String?) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                val printAdapter = webView.createPrintDocumentAdapter(jobName)
                printManager?.print(
                    jobName,
                    printAdapter,
                    PrintAttributes.Builder().build(),
                )
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }

    suspend fun pushToCounterPos(
        bridgeUrl: String,
        ref: String,
        amount: Double,
        customerName: String,
        onStatus: (String) -> Unit,
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val base = bridgeUrl.trim().trimEnd('/')
        if (base.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("Set POS Bridge URL in Settings first, or pick 'POS Card (Manual)'.")
            )
        }
        try {
            val payload = JSONObject().apply {
                put("reference", ref)
                put("amount_ngn", amount)
                put("customer_name", customerName)
            }.toString()
            val req = Request.Builder()
                .url("$base/api/pos/push")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Could not reach Counter POS (${res.code})"))
                }
            }
            onStatus("Sent to Counter POS! Waiting for card...")
            repeat(60) {
                delay(2000)
                val statusReq = Request.Builder()
                    .url("$base/api/pos/status/${Uri.encode(ref)}")
                    .get()
                    .build()
                httpClient.newCall(statusReq).execute().use { stRes ->
                    if (stRes.isSuccessful) {
                        val body = stRes.body?.string().orEmpty()
                        val st = runCatching { JSONObject(body).optString("status") }.getOrDefault("")
                        if (st == "PAID") return@withContext Result.success(true)
                        if (st == "FAILED") return@withContext Result.failure(IllegalStateException("Payment declined on POS."))
                    }
                }
            }
            Result.failure(IllegalStateException("POS timed out."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Bridge unreachable: ${e.message}"))
        }
    }
}
