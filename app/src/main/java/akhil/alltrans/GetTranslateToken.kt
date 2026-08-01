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

        /**
         * Creates the HTTP response cache used by translation requests.
         *
         * @return A cache stored in the application's cache directory with a 1 MiB size limit.
         */
        private fun createHttpsClientCache(): Cache {
            val cacheSize = 1024 * 1024 // 1 MiB
            val cacheDirectory = File(alltrans.context!!.cacheDir, "AllTransHTTPsCache")
            return Cache(cacheDirectory, cacheSize.toLong())
        }
    }

    @JvmField var getTranslate: GetTranslate? = null

    /**
     * Initializes the shared HTTP client when necessary and starts translation processing.
     */
    fun doAll() {
        available.acquireUninterruptibly()
        if (httpsClient == null) {
            val cache = createHttpsClientCache()
            httpsClient = OkHttpClient.Builder().cache(cache).build()
        }
        available.release()
        doInBackground()
    }

    /**
     * Routes the translation request to the configured provider and delivers the result.
     *
     * If translation fails, the original text is delivered after the configured delay when permitted.
     */
    private fun doInBackground() {
        val trans = getTranslate ?: return
        val textToBeTrans = trans.stringToBeTrans ?: return

        try {
            if (PreferenceList.TranslatorProvider == "p") {
                val targetLang = PreferenceList.TranslateToLanguage
                PuterTranslator.translate(textToBeTrans, targetLang) { translatedText ->
                    val result = if (translatedText.isNullOrBlank()) textToBeTrans else translatedText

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
                return
            }

            if (PreferenceList.TranslatorProvider == "g") {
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
                    return
                }
                val translatedString = cursor.getString(columnIndex)
                val mockRequest = Request.Builder().url("https://some-url.com").build()
                val response = Response.Builder()
                    .request(mockRequest)
                    .code(200)
                    .message("")
                    .protocol(Protocol.HTTP_2)
                    .body(translatedString.toResponseBody(null))
                    .build()

                // Create a real mockCall to avoid null!! NPE
                val mockCall = httpsClient!!.newCall(mockRequest)
                trans.onResponse(mockCall, response)

                cursor.close()
            } else if (PreferenceList.TranslatorProvider == "y") {
                val baseURL = "https://translate.yandex.net/api/v1.5/tr/translate?"
                val keyURL = "key=" + PreferenceList.SubscriptionKey
                val textURL = "&text=" + URLEncoder.encode(textToBeTrans, "UTF-8")
                val languageURL = "&lang=" + PreferenceList.TranslateFromLanguage + "-" + PreferenceList.TranslateToLanguage
                val fullURL = baseURL + keyURL + textURL + languageURL

                val request = Request.Builder()
                    .url(fullURL)
                    .get()
                    .build()

                utils.debugLog("In Thread " + Thread.currentThread().id + "  Enqueuing Request for new translation for : " + textToBeTrans)
                httpsClient!!.newCall(request).enqueue(trans)
            } else {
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
                    .addHeader("Ocp-Apim-Subscription-Key", PreferenceList.SubscriptionKey)
                    .addHeader("Content-Type", "application/json; charset=UTF-8")
                    .build()

                utils.debugLog("In Thread " + Thread.currentThread().id + "  Enqueuing Request for new translation for : " + textToBeTrans)
                httpsClient!!.newCall(request).enqueue(trans)
            }
        } catch (e: Exception) {
            Log.e("AllTrans", "AllTrans: Got error in getting translation as : " + Log.getStackTraceString(e))
            if (trans.canCallOriginal) {
                Handler(Looper.getMainLooper()).postDelayed({
                    trans.originalCallable?.callOriginalMethod(textToBeTrans, trans.userData!!)
                }, PreferenceList.Delay.toLong())
            }
        }
    }
}
