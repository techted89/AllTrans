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

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.text.MeasuredText
import android.os.Build
import android.text.AlteredCharSequence
import android.text.SpannableString
import android.text.SpannedString
import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.nio.CharBuffer

class DrawTextHookHandler : XposedInterface.Hooker, OriginalCallable {

    companion object {
        /**
         * Reduces the paint's text size until the text fits within the desired width.
         *
         * @param paint The paint whose text size is adjusted.
         * @param originalSize The initial text size.
         * @param desiredWidth The maximum text width.
         * @param text The text to measure.
         */
        private fun setTextSizeForWidth(paint: Paint, originalSize: Float, desiredWidth: Float, text: String) {
            var desiredTextSize = originalSize
            val bounds = Rect()
            paint.getTextBounds(text, 0, text.length, bounds)
            while (bounds.width() > desiredWidth) {
                desiredTextSize -= 1f
                paint.textSize = desiredTextSize
                paint.getTextBounds(text, 0, text.length, bounds)
            }
        }

        /**
         * Creates a copy of the paint with a text size adjusted to fit the specified text within the canvas width.
         *
         * @param paint The paint to copy.
         * @param canvas The canvas whose width constrains the text.
         * @param text The text whose size determines the adjusted paint size.
         * @return A copied paint configured for the specified text and canvas.
         */
        private fun copyPaint(paint: Paint, canvas: Canvas, text: String): Paint {
            val myPaint = Paint()
            myPaint.set(paint)
            myPaint.textSize = paint.textSize
            myPaint.color = paint.color
            setTextSizeForWidth(myPaint, paint.textSize, canvas.width.toFloat(), text)
            return myPaint
        }
    }

    /**
     * Invokes the original draw-text method with translated text and adjusted arguments.
     *
     * @param translatedString The text to draw.
     * @param userData The method-hook data containing the original method, receiver, and arguments.
     */
    override fun callOriginalMethod(translatedString: CharSequence, userData: Any) {
        val methodHookParam = userData as MyMethodHookParam
        val myMethod = methodHookParam.method as Method
        myMethod.isAccessible = true
        val myArgs = methodHookParam.args

        if (myArgs.isNotEmpty() && myArgs[0] != null) {
            if (myArgs[0].javaClass == CharArray::class.java || myArgs[0].javaClass == charArrayOf().javaClass) {
                myArgs[0] = translatedString.toString().toCharArray()
            } else if (myArgs[0].javaClass == AlteredCharSequence::class.java) {
                myArgs[0] = AlteredCharSequence.make(translatedString, null, 0, 0)
            } else if (myArgs[0].javaClass == CharBuffer::class.java) {
                val charBuffer = CharBuffer.allocate(translatedString.length + 1)
                charBuffer.append(translatedString)
                myArgs[0] = charBuffer
            } else if (myArgs[0].javaClass == SpannableString::class.java) {
                myArgs[0] = SpannableString(translatedString)
            } else if (myArgs[0].javaClass == SpannedString::class.java) {
                myArgs[0] = SpannedString(translatedString)
            } else if (myArgs[0].javaClass == String::class.java) {
                myArgs[0] = translatedString.toString()
            } else if (myArgs[0].javaClass == StringBuffer::class.java) {
                myArgs[0] = StringBuffer(translatedString)
            } else if (myArgs[0].javaClass == java.lang.StringBuilder::class.java) {
                myArgs[0] = java.lang.StringBuilder(translatedString)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (myArgs[0].javaClass == MeasuredText::class.java) {
                    myArgs[0] = MeasuredText.Builder(translatedString.toString().toCharArray()).build()
                }
            } else {
                myArgs[0] = translatedString
            }
        }

        val tempPaint = myArgs[myArgs.size - 1] as Paint
        val tempCanvas = methodHookParam.thisObject as Canvas
        if (myArgs[0] != null) {
            myArgs[myArgs.size - 1] = copyPaint(tempPaint, tempCanvas, myArgs[0].toString())
        }
        if (myArgs[1].javaClass == Int::class.java || myArgs[1].javaClass == java.lang.Integer::class.java) {
            myArgs[1] = 0
            myArgs[2] = 0
            if (translatedString != null) {
                myArgs[2] = translatedString.length
            }
        }
        if (myArgs.size >= 5 && (myArgs[3].javaClass == Int::class.java || myArgs[3].javaClass == java.lang.Integer::class.java)) {
            myArgs[3] = 0
            myArgs[4] = 0
            if (translatedString != null) {
                myArgs[4] = translatedString.length
            }
        }

        alltrans.hookAccess.acquireUninterruptibly()
        try {
            utils.debugLog("In Thread " + Thread.currentThread().id + " Invoking original function " + myMethod.name + " and setting text to " + myArgs[0].toString())
            val invoker = alltrans.instance.getInvoker(myMethod)
            invoker.setType(io.github.libxposed.api.XposedInterface.Invoker.Type.ORIGIN)
            invoker.invoke(methodHookParam.thisObject, *myArgs)
        } catch (e: Throwable) {
            utils.debugLog("Got error in invoking method as : " + Log.getStackTraceString(e))
        } finally {
            alltrans.hookAccess.release()
        }
    }

    /**
     * Intercepts canvas text-drawing calls to translate eligible text before rendering.
     *
     * @param chain The hooked method invocation and its arguments.
     * @return `null` after forwarding the call for original or translated rendering.
     */
    override fun intercept(chain: XposedInterface.Chain): Any? {
        try {
            val args = chain.args.toTypedArray()
            if (args[0] == null) {
                callOriginalMethod("", MyMethodHookParam(chain.executable as Method, chain.thisObject, args))
                return null
            }
            var stringArgs: String
            if (args[0].javaClass == CharArray::class.java || args[0].javaClass == charArrayOf().javaClass) {
                stringArgs = String(args[0] as CharArray)
            } else {
                stringArgs = args[0].toString()
            }
            if (args[1].javaClass == Int::class.java || args[1].javaClass == java.lang.Integer::class.java) {
                val start = args[1] as Int
                val count = args[2] as Int
                if (args[0].javaClass == CharArray::class.java || args[0].javaClass == charArrayOf().javaClass) {
                    stringArgs = stringArgs.substring(start, start + count)
                } else {
                    stringArgs = stringArgs.substring(start, count)
                }
            }

            val methodHookParam = MyMethodHookParam(chain.executable as Method, chain.thisObject, args)

            if (!SetTextHookHandler.isNotWhiteSpace(stringArgs)) {
                callOriginalMethod(stringArgs, methodHookParam)
                return null
            }
            utils.debugLog("Canvas: Found string for canvas drawText : " + args[0].toString())

            utils.debugLog("In Thread " + Thread.currentThread().id + " Recognized non-english string: $stringArgs")
            val getTranslate = GetTranslate()
            getTranslate.stringToBeTrans = stringArgs
            getTranslate.originalCallable = this
            getTranslate.userData = methodHookParam
            getTranslate.canCallOriginal = false

            val getTranslateToken = GetTranslateToken()
            getTranslateToken.getTranslate = getTranslate

            alltrans.cacheAccess.acquireUninterruptibly()
            if (PreferenceList.Caching && alltrans.cache.containsKey(stringArgs)) {
                val translatedString = alltrans.cache[stringArgs]
                utils.debugLog("In Thread " + Thread.currentThread().getId() + " found string in cache: " + stringArgs + " as " + translatedString)
                alltrans.cacheAccess.release()
                if (translatedString != null) {
                    callOriginalMethod(translatedString, methodHookParam)
                }
                return null
            } else {
                alltrans.cacheAccess.release()
                callOriginalMethod(stringArgs, methodHookParam)
            }
            getTranslateToken.doAll()
            return null
        } catch (e: Throwable) {
            utils.debugLog("Some Exception in drawText replaceHook - " + Log.getStackTraceString(e))
            return null
        }
    }
}
