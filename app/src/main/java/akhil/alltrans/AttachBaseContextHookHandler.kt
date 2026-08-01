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

import android.app.NotificationManager
import android.content.Context
import android.database.Cursor
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.text.MeasuredText
import android.net.Uri
import android.os.Build
import android.util.AttributeSet
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.TextView
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.util.HashMap

object AttachBaseContextHookHandler {

    /**
     * Loads package preferences and installs the configured text, WebView, canvas, and notification hooks.
     *
     * @param context The application context used to access package preferences and persistent cache data.
     */
    @JvmStatic
    fun readPrefAndHook(context: Context) {
        val packageName = context.packageName
        alltrans.context = context
        utils.debugLog("Successfully got context for package $packageName")

        utils.debugLog(alltrans.context!!.packageName)
        val oldUri = Uri.parse("content://akhil.alltrans.sharedPrefProvider/$packageName")

        val cursor = alltrans.context!!.contentResolver.query(oldUri, null, null, null, null)
        if (cursor == null || !cursor.moveToFirst()) {
            return
        }
        var columnIndex = cursor.getColumnIndex("sharedPreferences")
        if (columnIndex < 0) {
            cursor.close()
            return
        }
        val globalPref = cursor.getString(columnIndex)
        val localPref: String
        if (!cursor.moveToNext()) {
            localPref = globalPref
        } else {
            columnIndex = cursor.getColumnIndex("sharedPreferences")
            if (columnIndex < 0) {
                cursor.close()
                return
            }
            localPref = cursor.getString(columnIndex)
        }
        cursor.close()
        utils.debugLog("Got Global Prefs in the app as $globalPref")
        utils.debugLog("Got local Prefs in the app as $localPref")
        PreferenceList.getPref(globalPref, localPref, packageName)

        if (!PreferenceList.Enabled)
            return
        if (!PreferenceList.LocalEnabled)
            return

        utils.Debug = PreferenceList.Debug

        utils.debugLog("Alltrans is Enabled for Package $packageName")

        if (PreferenceList.Caching) {
            if (alltrans.cache.isEmpty()) {
                clearCacheIfNeeded(alltrans.context!!, PreferenceList.CachingTime)
                alltrans.cacheAccess.acquireUninterruptibly()
                try {
                    val fileInputStream = alltrans.context!!.openFileInput("AllTransCache")
                    val s = ObjectInputStream(fileInputStream)
                    if (alltrans.cache.isEmpty()) {
                        @Suppress("UNCHECKED_CAST")
                        alltrans.cache = s.readObject() as HashMap<String, String>
                    }
                    utils.debugLog("Successfully read old cache")
                    s.close()
                } catch (e: Throwable) {
                    utils.debugLog("Could not read cache ")
                    utils.debugLog(e.toString())
                    alltrans.cache = HashMap(10000)
                    alltrans.cache["ThisIsAPlaceHolderStringYouWillNeverEncounter"] = "ThisIsAPlaceHolderStringYouWillNeverEncounter"
                }
                alltrans.cacheAccess.release()
            }
        }

        //Hook all Text String methods
        val setTextHook = SetTextHookHandler()
        if (PreferenceList.SetText) {
            utils.tryHookMethod(TextView::class.java, "setText", arrayOf(CharSequence::class.java, TextView.BufferType::class.java, Boolean::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!), setTextHook)
        }
        if (PreferenceList.SetHint)
            utils.tryHookMethod(TextView::class.java, "setHint", arrayOf(CharSequence::class.java), setTextHook)

        if (PreferenceList.LoadURL) {
            // Hook WebView Constructor to inject JS object
            utils.tryHookConstructor(WebView::class.java, arrayOf(Context::class.java, AttributeSet::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Map::class.java, Boolean::class.javaPrimitiveType!!), WebViewOnCreateHookHandler())
            utils.tryHookMethod(WebView::class.java, "setWebViewClient", arrayOf(WebViewClient::class.java), WebViewSetClientHookHandler())
            utils.tryHookMethod(WebViewClient::class.java, "onPageFinished", arrayOf(WebView::class.java, String::class.java), WebViewOnLoadHookHandler())
        }

        if (PreferenceList.DrawText) {
            utils.tryHookMethod(Canvas::class.java, "drawText", arrayOf(CharArray::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
            utils.tryHookMethod(Canvas::class.java, "drawTextOnPath", arrayOf(CharArray::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Path::class.java, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
            utils.tryHookMethod(Canvas::class.java, "drawTextRun", arrayOf(CharArray::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
            utils.tryHookMethod(Canvas::class.java, "drawText", arrayOf(String::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
            utils.tryHookMethod(Canvas::class.java, "drawText", arrayOf(String::class.java, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
            utils.tryHookMethod(Canvas::class.java, "drawText", arrayOf(CharSequence::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
            utils.tryHookMethod(Canvas::class.java, "drawTextOnPath", arrayOf(String::class.java, Path::class.java, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
            utils.tryHookMethod(Canvas::class.java, "drawTextRun", arrayOf(CharSequence::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                utils.tryHookMethod(Canvas::class.java, "drawTextRun", arrayOf(MeasuredText::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
            }

            if (alltrans.baseRecordingCanvas != null) {
                utils.tryHookMethod(alltrans.baseRecordingCanvas!!, "drawText", arrayOf(CharArray::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
                utils.tryHookMethod(alltrans.baseRecordingCanvas!!, "drawTextOnPath", arrayOf(CharArray::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Path::class.java, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
                utils.tryHookMethod(alltrans.baseRecordingCanvas!!, "drawTextRun", arrayOf(CharArray::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
                utils.tryHookMethod(alltrans.baseRecordingCanvas!!, "drawText", arrayOf(String::class.java, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
                utils.tryHookMethod(alltrans.baseRecordingCanvas!!, "drawText", arrayOf(String::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
                utils.tryHookMethod(alltrans.baseRecordingCanvas!!, "drawText", arrayOf(CharSequence::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
                utils.tryHookMethod(alltrans.baseRecordingCanvas!!, "drawTextOnPath", arrayOf(String::class.java, Path::class.java, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
                utils.tryHookMethod(alltrans.baseRecordingCanvas!!, "drawTextRun", arrayOf(CharSequence::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    utils.tryHookMethod(alltrans.baseRecordingCanvas!!, "drawTextRun", arrayOf(MeasuredText::class.java, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Float::class.javaPrimitiveType!!, Boolean::class.javaPrimitiveType!!, Paint::class.java), alltrans.drawTextHook!!)
                }
            }
        }

        if (PreferenceList.Notif) {
            utils.tryHookAllMethods(NotificationManager::class.java, "notify", alltrans.notifyHook!!)
        }
    }

    /**
     * Clears the translation cache when the configured cache interval has elapsed.
     *
     * @param context The context used to access the cache files.
     * @param cachingTime The minimum interval between cache clears, in milliseconds.
     */
    @JvmStatic
    fun clearCacheIfNeeded(context: Context, cachingTime: Long) {
        if (cachingTime == 0L)
            return

        alltrans.cacheAccess.acquireUninterruptibly()

        var lastClearTime = 0L
        try {
            val fileInputStream = context.openFileInput("AllTransCacheClear")
            val objectInputStream = ObjectInputStream(fileInputStream)
            lastClearTime = objectInputStream.readObject() as Long
            objectInputStream.close()
        } catch (ignored: Throwable) {
        }

        if (lastClearTime < cachingTime) {
            try {
                lastClearTime = System.currentTimeMillis()
                val fileOutputStream = context.openFileOutput("AllTransCacheClear", 0)
                val objectOutputStream = ObjectOutputStream(fileOutputStream)
                objectOutputStream.writeObject(lastClearTime)
                objectOutputStream.close()

                context.deleteFile("AllTransCache")
            } catch (ignored: Throwable) {
            }
        }

        alltrans.cacheAccess.release()
    }
}
