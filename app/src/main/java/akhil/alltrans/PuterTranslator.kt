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

    /**
     * Initializes the headless WebView used for Puter.js translation and language detection.
     *
     * @param context Context used to create the WebView.
     */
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
                wv.addJavascriptInterface(PuterBridge(), "puterBridge")
                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        utils.debugLog("Headless Puter.js WebView loaded successfully!")
                        isInitialized = true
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

    /**
     * Translates text into the specified target language.
     *
     * @param text The text to translate.
     * @param targetLanguage The ISO language code for the target language.
     * @param callback Receives the translated text.
     */
    fun translate(text: String, targetLanguage: String, callback: (String) -> Unit) {
        val requestId = requestCounter.incrementAndGet()
        pendingTranslations[requestId] = callback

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

    /**
     * Detects the language of the specified text and delivers its ISO 639-1 code to the callback.
     *
     * @param text The text whose language should be detected.
     * @param callback Receives the detected language code, or an empty string if detection fails.
     */
    fun detectLanguage(text: String, callback: (String) -> Unit) {
        val requestId = requestCounter.incrementAndGet()
        pendingDetections[requestId] = callback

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

    private class PuterBridge {
        /**
         * Delivers a completed translation result to its pending callback.
         *
         * @param requestId The identifier of the translation request.
         * @param result The translated text.
         */
        @JavascriptInterface
        fun onTranslationResult(requestId: Int, result: String) {
            utils.debugLog("Puter translation result for request $requestId: $result")
            pendingTranslations.remove(requestId)?.invoke(result)
        }

        /**
         * Handles a translation failure and invokes the associated callback with an empty result.
         *
         * @param requestId The identifier of the failed translation request.
         * @param error The error message reported by the translation service.
         */
        @JavascriptInterface
        fun onTranslationError(requestId: Int, error: String) {
            utils.debugLog("Puter translation error for request $requestId: $error")
            pendingTranslations.remove(requestId)?.invoke("")
        }

        /**
         * Delivers a language detection result to the callback associated with a request.
         *
         * @param requestId The identifier of the detection request.
         * @param result The detected language code.
         */
        @JavascriptInterface
        fun onDetectionResult(requestId: Int, result: String) {
            utils.debugLog("Puter detection result for request $requestId: $result")
            pendingDetections.remove(requestId)?.invoke(result)
        }

        /**
         * Handles a failed language detection request.
         *
         * @param requestId The identifier of the failed request.
         * @param error The error message.
         */
        @JavascriptInterface
        fun onDetectionError(requestId: Int, error: String) {
            utils.debugLog("Puter detection error for request $requestId: $error")
            pendingDetections.remove(requestId)?.invoke("")
        }
    }
}
