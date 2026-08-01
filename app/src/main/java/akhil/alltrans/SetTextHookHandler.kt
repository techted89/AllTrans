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

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.text.AlteredCharSequence
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.SpannedString
import android.text.TextUtils
import android.text.method.ScrollingMovementMethod
import android.util.Log
import android.view.View
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.nio.CharBuffer

class SetTextHookHandler : XposedInterface.Hooker, OriginalCallable {

    companion object {
        /**
         * Determines whether a string contains at least one non-whitespace character.
         *
         * @param abc The string to evaluate.
         * @return `true` if the string is non-null, non-empty, and contains a non-whitespace character, `false` otherwise.
         */
        @JvmStatic
        fun isNotWhiteSpace(abc: String?): Boolean {
            return !(abc == null || "" == abc) && !abc.matches("^\\s*$".toRegex())
        }
    }

    /**
     * Invokes the hooked method with the translated text in the argument format it expects.
     *
     * @param translatedString The text to apply.
     * @param userData The hook metadata containing the original method invocation details.
     */
    override fun callOriginalMethod(translatedString: CharSequence, userData: Any) {
        val methodHookParam = userData as MyMethodHookParam
        val myMethod = methodHookParam.method as Method
        myMethod.isAccessible = true
        val myArgs = methodHookParam.args

        if (myMethod.name == "setText") {
            if (myArgs[0].javaClass == AlteredCharSequence::class.java) {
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
            } else {
                myArgs[0] = SpannableStringBuilder(translatedString)
            }
        } else {
            myArgs[0] = TextUtils.stringOrSpannedString(translatedString)
        }

        try {
            utils.debugLog("In Thread " + Thread.currentThread().id + " Invoking original function " + myMethod.name + " and setting text to " + myArgs[0].toString())

            val invoker = alltrans.instance.getInvoker(myMethod)
            invoker.setType(io.github.libxposed.api.XposedInterface.Invoker.Type.ORIGIN)
            invoker.invoke(methodHookParam.thisObject, *myArgs)

            utils.debugLog("In Thread " + Thread.currentThread().id + " Finished invoking original function " + myMethod.name + " and setting text to " + myArgs[0].toString())
        } catch (e: Throwable) {
            Log.e("AllTrans", "AllTrans: Got error in invoking method as : " + Log.getStackTraceString(e))
        }
    }

    /**
     * Intercepts text-setting calls to apply translation while preserving editable text behavior and configured scrolling.
     *
     * @param chain The Xposed hook chain for the intercepted method call.
     * @return `null` after handling the call, or the original result when the first argument is null.
     */
    @SuppressLint("ClickableViewAccessibility")
    override fun intercept(chain: XposedInterface.Chain): Any? {
        val args = chain.args.toTypedArray()
        if (args[0] == null) {
            return chain.proceed()
        }

        val stringArgs = args[0].toString()
        val thisObject = chain.thisObject
        val method = chain.executable as Method
        val methodHookParam = MyMethodHookParam(method, thisObject, args)

        try {
            val mGetDefaultEditable = thisObject.javaClass.getMethod("getDefaultEditable")
            mGetDefaultEditable.isAccessible = true
            val editable = mGetDefaultEditable.invoke(thisObject) as Boolean
            utils.debugLog("Is this Object is editable - $editable")
            if (editable && method.name != "setHint") {
                utils.debugLog("Not translating $stringArgs for editable TextView")
                callOriginalMethod(stringArgs, methodHookParam)
                return null
            }
            if (!editable && PreferenceList.Scroll) {
                val textView = thisObject as TextView
                textView.ellipsize = TextUtils.TruncateAt.MARQUEE
                textView.isSelected = true
                textView.marqueeRepeatLimit = -1
                val alreadyScrolling = textView.movementMethod
                if (alreadyScrolling == null) {
                    textView.isVerticalScrollBarEnabled = true
                    textView.movementMethod = ScrollingMovementMethod()
                    textView.setOnTouchListener { v, event ->
                        v.parent.requestDisallowInterceptTouchEvent(true)
                        false
                    }
                }
            }
        } catch (e: Throwable) {
            Log.e("AllTrans", "AllTrans: Got error in checking editable TextView : " + Log.getStackTraceString(e))
        }

        if (!isNotWhiteSpace(stringArgs)) {
            callOriginalMethod(stringArgs, methodHookParam)
            return null
        }

        utils.debugLog("In Thread " + Thread.currentThread().id + " Recognized non-english string: $stringArgs")
        val getTranslate = GetTranslate()
        getTranslate.stringToBeTrans = stringArgs
        getTranslate.originalCallable = this
        getTranslate.userData = methodHookParam
        getTranslate.canCallOriginal = true

        val getTranslateToken = GetTranslateToken()
        getTranslateToken.getTranslate = getTranslate

        callOriginalMethod(stringArgs, methodHookParam)

        alltrans.cacheAccess.acquireUninterruptibly()
        if (PreferenceList.Caching && alltrans.cache.containsKey(stringArgs)) {
            val translatedString = alltrans.cache[stringArgs]
            utils.debugLog("In Thread " + Thread.currentThread().id + " found string in cache: " + stringArgs + " as " + translatedString)
            alltrans.cacheAccess.release()

            Handler(Looper.getMainLooper()).postDelayed({
                if (translatedString != null) {
                    callOriginalMethod(translatedString, methodHookParam)
                }
            }, PreferenceList.Delay.toLong())

            return null
        } else {
            alltrans.cacheAccess.release()
        }

        getTranslateToken.doAll()
        return null
    }
}
