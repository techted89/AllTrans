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

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

object PreferenceList {
    @JvmField var Enabled = false
    @JvmField var LocalEnabled = false
    @JvmField var Debug = false

    @JvmField var SubscriptionKey = ""
    @JvmField var TranslateFromLanguage = ""
    @JvmField var TranslateToLanguage = ""
    @JvmField var TranslatorProvider = "g"

    @JvmField var FallbackTranslatorProvider = "p"
    @JvmField var FallbackApiKey = ""
    @JvmField var NvidiaApiKey = ""
    @JvmField var NvidiaModel = "meta/llama-3.1-8b-instruct"
    @JvmField var NvidiaFilterFree = true

    @JvmField var SetText = true
    @JvmField var SetHint = true
    @JvmField var LoadURL = true
    @JvmField var DrawText = false
    @JvmField var Notif = true

    @JvmField var Caching = true
    @JvmField var CachingTime = 0L
    @JvmField var Delay = 0
    @JvmField var DelayWebView = 500
    @JvmField var Scroll = false

    @JvmStatic
    fun getValue(pref: Map<String, Any>, key: String, defValue: Any): Any {
        return pref[key] ?: defValue
    }

    @JvmStatic
    fun getPref(globalPref: String?, localPref: String?, packageName: String?) {
        val gson = Gson()
        val type = object : TypeToken<Map<String, Any>>() {}.type

        var gPref: Map<String, Any> = if (!globalPref.isNullOrEmpty()) {
            gson.fromJson(globalPref, type)
        } else {
            emptyMap()
        }

        val lPref: Map<String, Any> = if (!localPref.isNullOrEmpty()) {
            gson.fromJson(localPref, type)
        } else {
            emptyMap()
        }

        Enabled = getValue(gPref, "Enabled", false) as Boolean
        LocalEnabled = getValue(gPref, packageName ?: "", false) as Boolean
        Debug = getValue(gPref, "Debug", false) as Boolean

        SubscriptionKey = getValue(gPref, "SubscriptionKey", "") as String
        TranslatorProvider = getValue(gPref, "TranslatorProvider", "g") as String

        FallbackTranslatorProvider = getValue(gPref, "FallbackTranslatorProvider", "p") as String
        FallbackApiKey = getValue(gPref, "FallbackApiKey", "") as String
        NvidiaApiKey = getValue(gPref, "NvidiaApiKey", "") as String
        NvidiaModel = getValue(gPref, "NvidiaModel", "meta/llama-3.1-8b-instruct") as String
        NvidiaFilterFree = getValue(gPref, "NvidiaFilterFree", true) as Boolean

        val rawClearCache = getValue(lPref, "ClearCacheTime", "0")
        CachingTime = if (rawClearCache is Number) rawClearCache.toLong() else rawClearCache.toString().toLongOrNull() ?: 0L

        if (getValue(lPref, "OverRide", false) as Boolean) {
            gPref = lPref
        }

        TranslateFromLanguage = getValue(gPref, "TranslateFromLanguage", "") as String
        TranslateToLanguage = getValue(gPref, "TranslateToLanguage", "") as String

        SetText = getValue(gPref, "SetText", true) as Boolean
        SetHint = getValue(gPref, "SetHint", true) as Boolean
        LoadURL = getValue(gPref, "LoadURL", true) as Boolean
        DrawText = getValue(gPref, "DrawText", false) as Boolean
        Notif = getValue(gPref, "Notif", true) as Boolean

        Caching = getValue(gPref, "Cache", true) as Boolean

        val rawDelay = getValue(gPref, "Delay", "0")
        Delay = if (rawDelay is Number) rawDelay.toInt() else rawDelay.toString().toIntOrNull() ?: 0

        Scroll = getValue(gPref, "Scroll", false) as Boolean

        val rawDelayWebView = getValue(gPref, "DelayWebView", "500")
        DelayWebView = if (rawDelayWebView is Number) rawDelayWebView.toInt() else rawDelayWebView.toString().toIntOrNull() ?: 500
    }
}
