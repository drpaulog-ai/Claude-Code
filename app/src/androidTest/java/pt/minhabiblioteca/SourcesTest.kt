package pt.minhabiblioteca

import android.annotation.SuppressLint
import android.util.Log
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Diagnóstico: que forma de pedido aceitam a Wook e a Bertrand num Android. */
@RunWith(AndroidJUnit4::class)
class SourcesTest {
    private val sb = StringBuilder()
    private fun out(m: String) {
        Log.i("FONTES", m)
        synchronized(sb) { sb.append(m).append(" ¶ ") }
    }

    private val chrome = "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private fun get(label: String, url: String, headers: Map<String, String>) {
        try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 15000; c.readTimeout = 15000
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            val hdr = c.headerFields.filterKeys { it != null }.entries
                .filter { it.key.lowercase() in setOf("server", "cf-ray", "x-cache", "set-cookie", "x-akamai-transformed", "via") }
                .joinToString { "${it.key}=${it.value.joinToString().take(80)}" }
            out("[$label] $code len=${body.length} hasLD=${body.contains("ld+json")} hdr: $hdr body0=${body.take(150).replace("\n", " ")}")
        } catch (e: Exception) {
            out("[$label] ERRO ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun webview(label: String, url: String) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val latch = CountDownLatch(1)
        var result = ""
        inst.runOnMainSync {
            val wv = WebView(inst.targetContext)
            wv.settings.javaScriptEnabled = true
            wv.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, u: String) {
                    view.evaluateJavascript("(function(){return document.documentElement.outerHTML})()") { html ->
                        result = "url=$u len=${html.length} hasLD=${html.contains("ld+json")} og=${Regex("og:image[^>]{0,200}").find(html)?.value?.take(160)}"
                        latch.countDown()
                    }
                }
            }
            wv.loadUrl(url)
        }
        latch.await(40, TimeUnit.SECONDS)
        out("[$label] WEBVIEW $result")
    }

    @Test
    fun variantes() {
        val wook = "https://www.wook.pt/pesquisa?keyword=9789895874125"
        val bert = "https://www.bertrand.pt/pesquisa/9789895874125"
        val full = mapOf(
            "User-Agent" to chrome,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
            "Accept-Language" to "pt-PT,pt;q=0.9,en;q=0.8",
            "Sec-Fetch-Dest" to "document", "Sec-Fetch-Mode" to "navigate", "Sec-Fetch-Site" to "none",
            "Sec-Fetch-User" to "?1", "Upgrade-Insecure-Requests" to "1",
            "sec-ch-ua" to "\"Chromium\";v=\"131\", \"Not_A Brand\";v=\"24\"", "sec-ch-ua-mobile" to "?1",
            "sec-ch-ua-platform" to "\"Android\"",
        )
        for ((name, url) in listOf("wook" to wook, "bertrand" to bert)) {
            get("$name app-atual", url, mapOf("User-Agent" to chrome, "Accept" to "text/html,application/xhtml+xml", "Accept-Language" to "pt-PT,pt;q=0.9"))
            get("$name so-UA", url, mapOf("User-Agent" to chrome))
            get("$name curl", url, mapOf("User-Agent" to "curl/8.5.0", "Accept" to "*/*"))
            get("$name sem-UA", url, emptyMap())
            get("$name completo", url, full)
            get("$name identity", url, full + ("Accept-Encoding" to "identity"))
        }
        get("wook-img", "https://img.wook.pt/images/o-palacio-das-lagrimas-jose-rodrigues-dos-santos/MXwzMzkxNTEyMHwzMzQ5MTE2OXwxNzkwODQ1NDQ1MDAwfHwzNjQyOA==/500x", emptyMap())
        webview("wook", wook)
        webview("bertrand", bert)
        throw AssertionError("DIAGNOSTICO ¶ $sb")
    }
}
