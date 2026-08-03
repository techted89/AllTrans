/*
 * Copyright 2017 Akhil Kedia
 * This file is part of AllTrans.
 *
 * AllTrans is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * AllTrans is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with AllTrans. If not, see <http://www.gnu.org/licenses/>.
 *
 */

package akhil.alltrans

import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.Semaphore

class GetTranslateToken {
    companion object {
        private val available = Semaphore(1, true)
        private var httpsClient: OkHttpClient? = null
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaTypeOrNull()

        private fun createHttpsClientCache(): Cache {
            val cacheSize = 1024 * 1024 // 1 MiB
            val cacheDirectory = File(alltrans.context!!.cacheDir, "AllTransHTTPsCache")
            return Cache(cacheDirectory, cacheSize.toLong())
        }
    }

    @JvmField var getTranslate: GetTranslate? = null

    fun doAll() {
        available.acquireUninterruptibly()
        if (httpsClient == null) {
            val cache = createHttpsClientCache()
            httpsClient = OkHttpClient.Builder().cache(cache).build()
        }
        available.release()
        doInBackground()
    }

    private fun doInBackground() {
        val trans = getTranslate ?: return
        val textToBeTrans = trans.stringToBeTrans ?: return
        val primaryProvider = PreferenceList.TranslatorProvider
        val primaryKey = PreferenceList.SubscriptionKey

        translateWithProvider(primaryProvider, primaryKey, textToBeTrans, false)
    }

    private fun translateWithProvider(provider: String, apiKey: String, textToBeTrans: String, isFallback: Boolean) {
        val trans = getTranslate ?: return
        utils.debugLog("Translating using provider: $provider (isFallback: $isFallback)")

        try {
            if (provider == "p") {
                // Puter.js translation
                val targetLang = PreferenceList.TranslateToLanguage
                PuterTranslator.translate(textToBeTrans, targetLang) { translatedText ->
                    if (translatedText.isNullOrBlank()) {
                        utils.debugLog("Puter translation failed or returned empty")
                        handleFailure(isFallback, textToBeTrans)
                    } else {
                        handleSuccess(textToBeTrans, translatedText)
                    }
                }
                return
            }

            if (provider == "n") {
                // NVIDIA NIM translation
                val nvidiaKey = if (PreferenceList.NvidiaApiKey.isNotEmpty()) PreferenceList.NvidiaApiKey else apiKey
                if (nvidiaKey.isEmpty()) {
                    utils.debugLog("NVIDIA NIM API Key is empty")
                    handleFailure(isFallback, textToBeTrans)
                    return
                }

                val model = PreferenceList.NvidiaModel
                val targetLang = PreferenceList.TranslateToLanguage

                val requestJson = JSONObject()
                requestJson.put("model", model)

                val messages = JSONArray()
                val userMsg = JSONObject()
                userMsg.put("role", "user")
                userMsg.put("content", "Translate this text to the language with ISO code '$targetLang'. Respond with ONLY the translation. Do NOT include any explanations, quotes, or notes. Text: $textToBeTrans")
                messages.put(userMsg)
                requestJson.put("messages", messages)
                requestJson.put("temperature", 0.2)
                requestJson.put("max_tokens", 1024)

                val body = requestJson.toString().toRequestBody(JSON_MEDIA_TYPE)
                val request = Request.Builder()
                    .url("https://integrate.api.nvidia.com/v1/chat/completions")
                    .post(body)
                    .addHeader("Authorization", "Bearer $nvidiaKey")
                    .addHeader("Content-Type", "application/json")
                    .build()

                httpsClient!!.newCall(request).enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        utils.debugLog("NVIDIA NIM HTTP request failed: ${e.message}")
                        handleFailure(isFallback, textToBeTrans)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val responseBody = response.body?.string()
                        response.body?.close()
                        if (!response.isSuccessful || responseBody.isNullOrEmpty()) {
                            utils.debugLog("NVIDIA NIM API returned error: ${response.code} / ${response.message}")
                            handleFailure(isFallback, textToBeTrans)
                            return
                        }

                        val textResult: String
                        try {
                            val json = JSONObject(responseBody)
                            val choice = json.getJSONArray("choices").getJSONObject(0)
                            textResult = choice.getJSONObject("message").getString("content").trim()
                            utils.debugLog("NVIDIA NIM translation success: $textResult")
                        } catch (e: Exception) {
                            utils.debugLog("Failed to parse NVIDIA NIM response: ${e.message}")
                            handleFailure(isFallback, textToBeTrans)
                            return
                        }
                        handleSuccess(textToBeTrans, textResult)
                    }
                })
                return
            }

            if (provider == "g") {
                val uri = Uri.Builder().scheme("content")
                    .authority("akhil.alltrans.gtransProvider")
                    .appendQueryParameter("from", PreferenceList.TranslateFromLanguage)
                    .appendQueryParameter("to", PreferenceList.TranslateToLanguage)
                    .appendQueryParameter("text", textToBeTrans).build()

                val cursor = alltrans.context!!.contentResolver.query(uri, null, null, null, null)
                if (cursor == null || !cursor.moveToFirst()) {
                    cursor?.close()
                    throw JSONException("Null or Empty Cursor from Google")
                }

                val columnIndex = cursor.getColumnIndex("translate")
                if (columnIndex < 0) {
                    cursor.close()
                    handleFailure(isFallback, textToBeTrans)
                    return
                }
                val translatedString = cursor.getString(columnIndex)
                cursor.close()

                if (translatedString.isNullOrEmpty()) {
                    handleFailure(isFallback, textToBeTrans)
                } else {
                    handleSuccess(textToBeTrans, translatedString)
                }
            } else if (provider == "y") {
                val baseURL = "https://translate.yandex.net/api/v1.5/tr/translate?"
                val keyURL = "key=$apiKey"
                val textURL = "&text=" + URLEncoder.encode(textToBeTrans, "UTF-8")
                val languageURL = "&lang=" + PreferenceList.TranslateFromLanguage + "-" + PreferenceList.TranslateToLanguage
                val fullURL = baseURL + keyURL + textURL + languageURL

                val request = Request.Builder()
                    .url(fullURL)
                    .get()
                    .build()

                httpsClient!!.newCall(request).enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        utils.debugLog("Yandex HTTP request failed: ${e.message}")
                        handleFailure(isFallback, textToBeTrans)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val responseBody = response.body?.string()
                        response.body?.close()
                        if (!response.isSuccessful || responseBody.isNullOrEmpty()) {
                            handleFailure(isFallback, textToBeTrans)
                            return
                        }
                        val translated: String
                        try {
                            var temp = responseBody
                            temp = temp.substring(temp.indexOf("<text>") + 6, temp.lastIndexOf("</text>"))
                            translated = utils.XMLUnescape(temp)
                        } catch (e: Exception) {
                            handleFailure(isFallback, textToBeTrans)
                            return
                        }
                        handleSuccess(textToBeTrans, translated)
                    }
                })
            } else {
                // Microsoft translation
                val baseURL = "https://api.cognitive.microsofttranslator.com/translate?api-version=3.0"
                var languageURL = "&to=" + PreferenceList.TranslateToLanguage
                if (PreferenceList.TranslateFromLanguage != "auto") {
                    languageURL += "&from=" + PreferenceList.TranslateFromLanguage
                }
                val fullURL = baseURL + languageURL

                val requestBodyJson = JSONArray().put(JSONObject().put("Text", textToBeTrans)).toString()
                val body = requestBodyJson.toRequestBody(JSON_MEDIA_TYPE)

                val request = Request.Builder()
                    .url(fullURL)
                    .method("POST", body)
                    .addHeader("Ocp-Apim-Subscription-Key", apiKey)
                    .addHeader("Content-Type", "application/json; charset=UTF-8")
                    .build()

                httpsClient!!.newCall(request).enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        utils.debugLog("Microsoft HTTP request failed: ${e.message}")
                        handleFailure(isFallback, textToBeTrans)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val responseBody = response.body?.string()
                        response.body?.close()
                        if (!response.isSuccessful || responseBody.isNullOrEmpty()) {
                            handleFailure(isFallback, textToBeTrans)
                            return
                        }
                        val translated: String
                        try {
                            val temp = JSONArray(responseBody).getJSONObject(0).getJSONArray("translations").getJSONObject(0).getString("text")
                            translated = utils.XMLUnescape(temp)
                        } catch (e: Exception) {
                            handleFailure(isFallback, textToBeTrans)
                            return
                        }
                        handleSuccess(textToBeTrans, translated)
                    }
                })
            }
        } catch (e: Exception) {
            Log.e("AllTrans", "AllTrans: Error in translation provider $provider: " + Log.getStackTraceString(e))
            handleFailure(isFallback, textToBeTrans)
        }
    }

    private fun handleSuccess(textToBeTrans: String, result: String) {
        val trans = getTranslate ?: return

        if (PreferenceList.Caching) {
            alltrans.cacheAccess.acquireUninterruptibly()
            alltrans.cache[textToBeTrans] = result
            alltrans.cache[result] = result
            alltrans.cacheAccess.release()
        }

        if (trans.canCallOriginal) {
            Handler(Looper.getMainLooper()).post {
                trans.originalCallable?.callOriginalMethod(result, trans.userData!!)
            }
        } else {
            trans.originalCallable?.callOriginalMethod(result, trans.userData!!)
        }
    }

    private fun handleFailure(isFallback: Boolean, textToBeTrans: String) {
        val trans = getTranslate ?: return

        if (!isFallback) {
            // Trigger fallback
            val fallbackProvider = PreferenceList.FallbackTranslatorProvider
            val primaryProvider = PreferenceList.TranslatorProvider

            // Only use fallback if it's a different provider than the primary
    private fun handleFailure(isFallback: Boolean, textToBeTrans: String) {
        val trans = getTranslate ?: return

        if (!isFallback) {
            val fallbackProvider = PreferenceList.FallbackTranslatorProvider
            if (fallbackProvider == PreferenceList.TranslatorProvider) {
                utils.debugLog("Fallback provider equals primary provider. Skipping fallback.")
                handleFailure(true, textToBeTrans)
                return
            }
            val fallbackKey = if (PreferenceList.FallbackApiKey.isNotEmpty()) PreferenceList.FallbackApiKey else PreferenceList.SubscriptionKey
            utils.debugLog("Primary translation failed. Triggering fallback to provider: $fallbackProvider")
            translateWithProvider(fallbackProvider, fallbackKey, textToBeTrans, true)
        } else {
            // Fail and use the original text as a last resort
            utils.debugLog("Fallback translation also failed. Using original text.")
            if (trans.canCallOriginal) {
                Handler(Looper.getMainLooper()).postDelayed({
                    trans.originalCallable?.callOriginalMethod(textToBeTrans, trans.userData!!)
                }, PreferenceList.Delay.toLong())
            } else {
                trans.originalCallable?.callOriginalMethod(textToBeTrans, trans.userData!!)
            }
        }
    }
}
