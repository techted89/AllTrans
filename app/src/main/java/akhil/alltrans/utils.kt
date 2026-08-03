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

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.io.StringWriter
import java.util.Collections
import java.util.Locale

object utils {
    @JvmField
    var Debug = true

    @JvmStatic
    fun isExpModuleActive(context: Context?): Boolean {
        if (context == null) {
            throw IllegalArgumentException("context must not be null!!")
        }

        try {
            val contentResolver = context.contentResolver
            val uri = Uri.parse("content://me.weishu.exposed.CP/")
            var result: Bundle? = null
            try {
                result = contentResolver.call(uri, "active", null, null)
            } catch (e: RuntimeException) {
                try {
                    val intent = Intent("me.weishu.exp.ACTION_ACTIVE")
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                } catch (e1: Throwable) {
                    return false
                }
            }
            if (result == null) {
                result = contentResolver.call(uri, "active", null, null)
            }

            if (result == null) {
                return false
            }
            return result.getBoolean("active", false)
        } catch (ignored: Throwable) {
        }
        return false
    }

    @JvmStatic
    fun getExpApps(context: Context): List<String> {
        val result: Bundle? = try {
            context.contentResolver.call(Uri.parse("content://me.weishu.exposed.CP/"), "apps", null, null)
        } catch (e: Throwable) {
            return Collections.emptyList()
        }

        if (result == null) {
            return Collections.emptyList()
        }
        val list = result.getStringArrayList("apps")
        return list ?: Collections.emptyList()
    }

    @JvmStatic
    fun debugLog(str: String) {
        if (Debug) {
            if (str.length > 3900) {
                Log.i("AllTrans", "AllTrans: " + str.substring(0, 3900))
                debugLog(str.substring(3900))
            } else {
                Log.i("AllTrans", "AllTrans: $str")
            }
        }
    }

    @JvmStatic
    fun tryHookMethod(clazz: Class<*>, methodName: String, parameterTypes: Array<Class<*>>, hooker: XposedInterface.Hooker) {
        try {
            val method = clazz.getDeclaredMethod(methodName, *parameterTypes)
            alltrans.instance.hook(method).setPriority(XposedInterface.PRIORITY_DEFAULT).intercept(hooker)
        } catch (e: Throwable) {
            debugLog("Cannot hook method - " + clazz.canonicalName + " - " + methodName + " - " + Log.getStackTraceString(e))
        }
    }

    @JvmStatic
    fun tryHookMethod(className: String, classLoader: ClassLoader, methodName: String, parameterTypes: Array<Class<*>>, hooker: XposedInterface.Hooker) {
        try {
            val clazz = classLoader.loadClass(className)
            tryHookMethod(clazz, methodName, parameterTypes, hooker)
        } catch (e: Throwable) {
            debugLog("Cannot hook method - " + className + " - " + methodName + " - " + Log.getStackTraceString(e))
        }
    }

    @JvmStatic
    fun tryHookConstructor(clazz: Class<*>, parameterTypes: Array<Class<*>>, hooker: XposedInterface.Hooker) {
        try {
            val constructor = clazz.getDeclaredConstructor(*parameterTypes)
            alltrans.instance.hook(constructor).setPriority(XposedInterface.PRIORITY_DEFAULT).intercept(hooker)
        } catch (e: Throwable) {
            debugLog("Cannot hook constructor - " + clazz.canonicalName + " - " + Log.getStackTraceString(e))
        }
    }

    @JvmStatic
    fun tryHookAllMethods(clazz: Class<*>, methodName: String, hooker: XposedInterface.Hooker) {
        try {
            val methods = clazz.getDeclaredMethods()
            for (method in methods) {
                if (method.name == methodName) {
                    try {
                        alltrans.instance.hook(method).setPriority(XposedInterface.PRIORITY_DEFAULT).intercept(hooker)
                    } catch (e: Throwable) {
                        debugLog("Cannot hook method overload - " + clazz.canonicalName + " - " + methodName + " - " + Log.getStackTraceString(e))
                    }
                }
            }
        } catch (e: Throwable) {
            debugLog("Cannot hook all methods - " + clazz.canonicalName + " - " + methodName + " - " + Log.getStackTraceString(e))
        }
    }

    @JvmStatic
    fun XMLUnescape(s: String): String {
        var retVal = s.replace("&amp;", "&")
        retVal = retVal.replace("&quot;", "\"")
        retVal = retVal.replace("&apos;", "'")
        retVal = retVal.replace("&lt;", "<")
        retVal = retVal.replace("&gt;", ">")
        retVal = retVal.replace("&#xD;", "\r")
        retVal = retVal.replace("&#xA;", "\n")

        retVal = retVal.replace("&amp;", "&")
        retVal = retVal.replace("&quot;", "\"")
        retVal = retVal.replace("&apos;", "'")
        retVal = retVal.replace("&lt;", "<")
        retVal = retVal.replace("&gt;", ">")
        retVal = retVal.replace("&#xD;", "\r")
        retVal = retVal.replace("&#xA;", "\n")
        return retVal
    }

    @JvmStatic
    fun javaScriptEscape(str: String?): String? {
        if (str == null) {
            return null
        }
        val writer = StringWriter(str.length * 2)
        val sz = str.length
        for (i in 0 until sz) {
            val ch = str[i]

            if (ch.code > 0xfff) {
                writer.write("\\u" + hex(ch))
            } else if (ch.code > 0xff) {
                writer.write("\\u0" + hex(ch))
            } else if (ch.code > 0x7f) {
                writer.write("\\u00" + hex(ch))
            } else if (ch.code < 32) {
                when (ch) {
                    '\b' -> {
                        writer.write('\\'.code)
                        writer.write('b'.code)
                    }
                    '\n' -> {
                        writer.write('\\'.code)
                        writer.write('n'.code)
                    }
                    '\t' -> {
                        writer.write('\\'.code)
                        writer.write('t'.code)
                    }
                    '\u000c' -> {
                        writer.write('\\'.code)
                        writer.write('f'.code)
                    }
                    '\r' -> {
                        writer.write('\\'.code)
                        writer.write('r'.code)
                    }
                    else -> if (ch.code > 0xf) {
                        writer.write("\\u00" + hex(ch))
                    } else {
                        writer.write("\\u000" + hex(ch))
                    }
                }
            } else {
                when (ch) {
                    '\'' -> {
                        writer.write('\\'.code)
                        writer.write('\''.code)
                    }
                    '"' -> {
                        writer.write('\\'.code)
                        writer.write('"'.code)
                    }
                    '\\' -> {
                        writer.write('\\'.code)
                        writer.write('\\'.code)
                    }
                    '/' -> {
                        writer.write('\\'.code)
                        writer.write('/'.code)
                    }
                    else -> writer.write(ch.code)
                }
            }
        }
        return writer.toString()
    }

    private fun hex(ch: Char): String {
        return Integer.toHexString(ch.code).toUpperCase(Locale.ENGLISH)
    }
}
