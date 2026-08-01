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

import android.os.Handler
import android.os.Looper
import android.util.Log
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import org.json.JSONArray
import java.io.IOException

class GetTranslate : Callback {
    @JvmField var stringToBeTrans: String? = null
    @JvmField var originalCallable: OriginalCallable? = null
    @JvmField var canCallOriginal = false
    @JvmField var userData: Any? = null
    private var translatedString: String? = null

    /**
     * Processes the translation response and forwards the resulting text to the original callback.
     *
     * Failed or unrecognized responses use the original source text as the translation.
     */
    override fun onResponse(call: Call, response: Response) {
        try {
            if (response.code != 200) {
                utils.debugLog("Got response code as : ${response.code}")
                translatedString = stringToBeTrans
                try {
                    val result = response.body?.string()
                    response.body?.close()
                    utils.debugLog("Got response body as : $result")
                } catch (ignored: Exception) {
                }
            } else {
                try {
                    val result = response.body?.string()
                    response.body?.close()

                    utils.debugLog("In Thread ${Thread.currentThread().id} In GetTranslate, setting: $stringToBeTrans got response as $result")
                    translatedString = result
                    if (PreferenceList.TranslatorProvider == "y") {
                        translatedString = result?.substring(result.indexOf("<text>") + 6, result.lastIndexOf("</text>"))
                    } else if (PreferenceList.TranslatorProvider == "m") {
                        translatedString = JSONArray(result).getJSONObject(0).getJSONArray("translations").getJSONObject(0).getString("text")
                    }
                    translatedString = utils.XMLUnescape(translatedString ?: "")
                } catch (e: Throwable) {
                    Log.e("AllTrans", "AllTrans: Got error in getting string from translation as : ${Log.getStackTraceString(e)}")
                    translatedString = stringToBeTrans
                }

                if (translatedString == null) {
                    translatedString = ""
                }

                if (PreferenceList.Caching) {
                    alltrans.cacheAccess.acquireUninterruptibly()
                    alltrans.cache[stringToBeTrans ?: ""] = translatedString!!
                    alltrans.cache[translatedString!!] = translatedString!!
                    alltrans.cacheAccess.release()
                }

                utils.debugLog("In Thread ${Thread.currentThread().id} In GetTranslate, setting: $stringToBeTrans to :$translatedString")
            }
        } catch (e: Throwable) {
            Log.e("AllTrans", "AllTrans: Got error in getting translation as : ${Log.getStackTraceString(e)}")
            translatedString = stringToBeTrans
        } finally {
            utils.debugLog("In Thread ${Thread.currentThread().id} In GetTranslate calling callOriginalMethod with argument - $translatedString")

            if (canCallOriginal) {
                Handler(Looper.getMainLooper()).post {
                    originalCallable?.callOriginalMethod(translatedString ?: "", userData!!)
                }
            }
        }
    }

    /**
     * Handles a failed translation request by using the original text and optionally notifying the callback after the configured delay.
     */
    override fun onFailure(call: Call, e: IOException) {
        Log.e("AllTrans", "AllTrans: Got error in getting translation as : ${Log.getStackTraceString(e)}")
        translatedString = stringToBeTrans

        if (canCallOriginal) {
            Handler(Looper.getMainLooper()).postDelayed({
                originalCallable?.callOriginalMethod(translatedString ?: "", userData!!)
            }, PreferenceList.Delay.toLong())
        }
    }
}
