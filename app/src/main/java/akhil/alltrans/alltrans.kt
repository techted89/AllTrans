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
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam
import java.lang.reflect.Method
import java.util.HashMap
import java.util.concurrent.Semaphore

class alltrans : XposedModule() {

    companion object {
        @JvmField
        val cacheAccess = Semaphore(1, true)
        @JvmField
        val hookAccess = Semaphore(1, true)

        @JvmField
        @SuppressLint("StaticFieldLeak")
        var drawTextHook: DrawTextHookHandler? = null

        @JvmField
        @SuppressLint("StaticFieldLeak")
        var notifyHook: NotificationHookHandler? = null

        @JvmField
        @SuppressLint("StaticFieldLeak")
        var virtWebViewOnLoad: VirtWebViewOnLoad? = null

        @JvmField
        var cache = HashMap<String, String>()

        @JvmField
        @SuppressLint("StaticFieldLeak")
        var context: Context? = null

        @JvmField
        var baseRecordingCanvas: Class<*>? = null

        @JvmField
        var settingsHooked = false

        lateinit var instance: alltrans
    }

    init {
        instance = this
        drawTextHook = DrawTextHookHandler()
        notifyHook = NotificationHookHandler()
        virtWebViewOnLoad = VirtWebViewOnLoad()
    }

    /**
     * Installs package-specific hooks and initializes application-level translation handling for the loaded package.
     *
     * @param param Details of the loaded package and its class loader.
     */
    override fun onPackageLoaded(param: PackageLoadedParam) {
        val packageName = param.packageName
        val classLoader = param.defaultClassLoader

        if ("com.android.providers.settings" == packageName) {
            log(Log.INFO, "AllTrans", "AllTrans: got settings provider package ")
            if (!settingsHooked) {
                try {
                    hookSettings(classLoader)
                    settingsHooked = true
                } catch (e: Throwable) {
                    log(Log.ERROR, "AllTrans", "AllTrans: failed to hook settings: " + Log.getStackTraceString(e))
                }
            }
        }

        // Log package
        log(Log.INFO, "AllTrans", "in package beginning : $packageName")

        try {
            baseRecordingCanvas = classLoader.loadClass("android.graphics.BaseRecordingCanvas")
        } catch (e: Throwable) {
            log(Log.INFO, "AllTrans", "Cannot find baseRecordingCanvas")
        }

        // Hook Application onCreate
        try {
            hook(Application::class.java.getDeclaredMethod("onCreate"))
                .intercept { chain ->
                    utils.debugLog("AllTrans: in OnCreate of Application")
                    val application = chain.thisObject as Application

                    try {
                        if (context == null) {
                            AttachBaseContextHookHandler.readPrefAndHook(application)
                        } else {
                            utils.debugLog("AllTrans: returning because context already not null in appOnCreateHookHandler")
                        }

                        // Initialize PuterTranslator safely here inside Application.onCreate
                        PuterTranslator.init(application)
                    } catch (e: Throwable) {
                        utils.debugLog("Caught Exception in appOnCreateHookHandler " + Log.getStackTraceString(e))
                    }

                    val myActivityLifecycleCallbacks = MyActivityLifecycleCallbacks()
                    application.registerActivityLifecycleCallbacks(myActivityLifecycleCallbacks)
                    chain.proceed()
                }
        } catch (e: Throwable) {
            utils.debugLog("Cannot hook Application.onCreate - " + Log.getStackTraceString(e))
        }

        // Hook ContextWrapper attachBaseContext
        try {
            hook(ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java))
                .intercept { chain ->
                    try {
                        val ctx = chain.getArg(0) as Context
                        val pkg = ctx.packageName
                        utils.debugLog("AllTrans: in attachBaseContext of ContextWrapper for package $pkg")
                        if (ctx.applicationContext == null) {
                            utils.debugLog("AllTrans: returning because null context for package $pkg")
                            return@intercept chain.proceed()
                        }
                        if (context != null) {
                            utils.debugLog("AllTrans: returning because context already not null for package $pkg")
                            return@intercept chain.proceed()
                        }

                        val applicationContext = ctx.applicationContext
                        AttachBaseContextHookHandler.readPrefAndHook(applicationContext)
                    } catch (e: Throwable) {
                        utils.debugLog("Caught Exception in attachBaseContext " + Log.getStackTraceString(e))
                    }
                    chain.proceed()
                }
        } catch (e: Throwable) {
            utils.debugLog("Cannot hook ContextWrapper.attachBaseContext - " + Log.getStackTraceString(e))
        }
    }

    /**
     * Installs a hook that redirects matching SettingsProvider queries to the AllTrans content provider.
     *
     * @param classLoader The class loader used to locate the SettingsProvider implementation.
     */
    private fun hookSettings(classLoader: ClassLoader) {
        utils.debugLog("AllTrans: Trying to hook settings ")
        @SuppressLint("PrivateApi")
        val clsSet = Class.forName("com.android.providers.settings.SettingsProvider", false, classLoader)

        utils.debugLog("AllTrans: Got method to hook settings ")
        val mQuery = clsSet.getMethod("query", Uri::class.java, Array<String>::class.java, String::class.java, Array<String>::class.java, String::class.java)

        hook(mQuery).intercept { chain ->
            utils.debugLog("beforeHookedMethod mQuery Settings: ")
            try {
                val uri = chain.getArg(0) as? Uri
                if (uri != null && uri.toString().contains("alltransProxyProviderURI")) {
                    utils.debugLog("AllTrans: got projection xlua ")
                    val ident = Binder.clearCallingIdentity()
                    try {
                        val thisObject = chain.thisObject
                        val mGetContext = thisObject.javaClass.getMethod("getContext")
                        val ctx = mGetContext.invoke(thisObject) as Context

                        utils.debugLog("AllTrans: Trying to allow blocking ")
                        val mAllow = Binder::class.java.getMethod("allowBlockingForCurrentThread")
                        mAllow.invoke(null)

                        utils.debugLog("AllTrans: Old URI " + uri.toString())
                        val newUriString = uri.toString().replace("content://settings/system/alltransProxyProviderURI/", "content://akhil.alltrans.")
                        val newUri = Uri.parse(newUriString)
                        utils.debugLog("AllTrans: New URI " + newUri.toString())

                        val cursor = ctx.contentResolver.query(newUri, null, null, null, null)

                        val mDefault = Binder::class.java.getMethod("defaultBlockingForCurrentThread")
                        mDefault.invoke(null)

                        utils.debugLog("AllTrans: setting query result")
                        return@intercept cursor
                    } catch (ex: Throwable) {
                        utils.debugLog(Log.getStackTraceString(ex))
                        Binder.restoreCallingIdentity(ident)
                        return@intercept null
                    }
                }
            } catch (ex: Throwable) {
                utils.debugLog(Log.getStackTraceString(ex))
            }
            chain.proceed()
        }
    }
}
