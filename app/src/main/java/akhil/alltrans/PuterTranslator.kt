/*
 * Copyright 2024 Akhil Kedia
 * This file is part of AllTrans.
 */

package akhil.alltrans

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

object PuterTranslator {
    private var webView: WebView? = null
    private val requestCounter = AtomicInteger(0)
    private val pendingTranslations = ConcurrentHashMap<Int, (String) -> Unit>()
    private val pendingDetections = ConcurrentHashMap<Int, (String) -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isInitialized = false
    private val requestQueue = mutableListOf<() -> Unit>()
    private const val REQUEST_TIMEOUT_MS = 30000L

    fun init(context: Context) {
        if (isInitialized) return

        // Prevent running WebView in system/root processes
        val myUid = android.os.Process.myUid()
        if (myUid < 10000) {
            utils.debugLog("Skipping Puter.js initialization in non-application process $myUid")
            return
        }

        mainHandler.post {
            try {
                val wv = WebView(context.applicationContext)
                @SuppressLint("SetJavaScriptEnabled")
                wv.settings.javaScriptEnabled = true
                wv.settings.allowFileAccess = false
                wv.settings.allowContentAccess = false
                wv.addJavascriptInterface(PuterBridge(), "puterBridge")
                wv.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                        // Only allow HTTPS navigation to js.puter.com
                        if (url != null && url.startsWith("https://js.puter.com")) {
                            return false
                        }
                        return true
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        utils.debugLog("Headless Puter.js WebView loaded successfully!")
                        isInitialized = true
                        synchronized(requestQueue) {
                            requestQueue.forEach { it.invoke() }
                            requestQueue.clear()
                        }
                    }
                }

                val html = """
                    <!DOCTYPE html>
                    <html>
                    <head>
                        <script src="https://js.puter.com/v2/"></script>
                        <script>
                            function translateText(text, targetLanguage, requestId) {
                                var prompt = "Translate this text to the language with ISO code '" + targetLanguage + "'. Respond with ONLY the translation. Do NOT include any explanations, quotes, or notes. Text: " + text;
                                puter.ai.chat(prompt)
                                    .then(function(res) {
                                        var translation = res;
                                        if (res && res.response && res.response.text) {
                                            translation = res.response.text;
                                        }
                                        if (res && res.completion) {
                                            translation = res.completion;
                                        }
                                        puterBridge.onTranslationResult(requestId, translation);
                                    })
                                    .catch(function(err) {
                                        puterBridge.onTranslationError(requestId, err.toString());
                                    });
                            }

                            function detectLanguage(text, requestId) {
                                var prompt = "What language is this text written in? Respond with only the ISO 639-1 code (e.g. 'en', 'es', 'ko'). Respond with ONLY the code. Do NOT include any explanations, quotes, or notes. Text: " + text;
                                puter.ai.chat(prompt)
                                    .then(function(res) {
                                        var code = res;
                                        if (res && res.response && res.response.text) {
                                            code = res.response.text;
                                        }
                                        if (res && res.completion) {
                                            code = res.completion;
                                        }
                                        code = code.trim().toLowerCase();
                                        if (code.length > 2) {
                                            code = code.substring(0, 2);
                                        }
                                        puterBridge.onDetectionResult(requestId, code);
                                    })
                                    .catch(function(err) {
                                        puterBridge.onDetectionError(requestId, err.toString());
                                    });
                            }
                        </script>
                    </head>
                    <body>
                        Headless Puter Translation Host
                    </body>
                    </html>
                """.trimIndent()

                wv.loadDataWithBaseURL("https://js.puter.com", html, "text/html", "UTF-8", null)
                webView = wv
            } catch (e: Throwable) {
                utils.debugLog("Failed to initialize Headless Puter WebView: " + Log.getStackTraceString(e))
            }
        }
    }

    fun translate(text: String, targetLanguage: String, callback: (String) -> Unit) {
        val requestId = requestCounter.incrementAndGet()
        pendingTranslations[requestId] = callback

        // Setup timeout
        mainHandler.postDelayed({
            val removedCallback = pendingTranslations.remove(requestId)
            if (removedCallback != null) {
                utils.debugLog("Puter translation request $requestId timed out")
                removedCallback.invoke("")
            }
        }, REQUEST_TIMEOUT_MS)

        val executeRequest = {
            mainHandler.post {
                if (webView == null) {
                    utils.debugLog("Puter WebView is null. Retrying initialization.")
                    alltrans.context?.let { init(it) }
                }
                val escapedText = utils.javaScriptEscape(text) ?: ""
                utils.debugLog("Puter translating text: $text")
                webView?.evaluateJavascript("translateText('$escapedText', '$targetLanguage', $requestId)", null)
            }
        }

        if (!isInitialized) {
            synchronized(requestQueue) {
                requestQueue.add(executeRequest)
            }
        } else {
            executeRequest.invoke()
        }
    }

    fun detectLanguage(text: String, callback: (String) -> Unit) {
        val requestId = requestCounter.incrementAndGet()
        pendingDetections[requestId] = callback

        // Setup timeout
        mainHandler.postDelayed({
            val removedCallback = pendingDetections.remove(requestId)
            if (removedCallback != null) {
                utils.debugLog("Puter detection request $requestId timed out")
                removedCallback.invoke("")
            }
        }, REQUEST_TIMEOUT_MS)

        val executeRequest = {
            mainHandler.post {
                if (webView == null) {
                    utils.debugLog("Puter WebView is null. Retrying initialization.")
                    alltrans.context?.let { init(it) }
                }
                val escapedText = utils.javaScriptEscape(text) ?: ""
                utils.debugLog("Puter detecting language for text: $text")
                webView?.evaluateJavascript("detectLanguage('$escapedText', $requestId)", null)
            }
        }

        if (!isInitialized) {
            synchronized(requestQueue) {
                requestQueue.add(executeRequest)
            }
        } else {
            executeRequest.invoke()
        }
    }

    fun cleanup() {
        mainHandler.post {
            webView?.destroy()
            webView = null
            isInitialized = false
        }
    }

    private class PuterBridge {
        @JavascriptInterface
        fun onTranslationResult(requestId: Int, result: String) {
            utils.debugLog("Puter translation result for request $requestId: $result")
            pendingTranslations.remove(requestId)?.invoke(result)
        }

        @JavascriptInterface
        fun onTranslationError(requestId: Int, error: String) {
            utils.debugLog("Puter translation error for request $requestId: $error")
            pendingTranslations.remove(requestId)?.invoke("")
        }

        @JavascriptInterface
        fun onDetectionResult(requestId: Int, result: String) {
            utils.debugLog("Puter detection result for request $requestId: $result")
            pendingDetections.remove(requestId)?.invoke(result)
        }

        @JavascriptInterface
        fun onDetectionError(requestId: Int, error: String) {
            utils.debugLog("Puter detection error for request $requestId: $error")
            pendingDetections.remove(requestId)?.invoke("")
        }
    }
}
