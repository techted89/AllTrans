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
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import io.github.libxposed.api.XposedInterface

class WebViewOnCreateHookHandler : XposedInterface.Hooker {
    @SuppressLint("JavascriptInterface", "AddJavascriptInterface", "SetJavaScriptEnabled")
    override fun intercept(chain: XposedInterface.Chain): Any? {
        val result = chain.proceed()
        utils.debugLog("we are after webview Constructor!")

        // Only enable JavaScript and register bridge if user has opted in via LoadURL preference
        if (!PreferenceList.LoadURL) {
            utils.debugLog("LoadURL preference is disabled, skipping WebView JavaScript and bridge registration")
            return result
        }

        val webView = chain.thisObject as WebView
        val webSettings: WebSettings = webView.settings
        webSettings.javaScriptEnabled = true

        val bridge = alltrans.virtWebViewOnLoad ?: return result
        webView.addJavascriptInterface(bridge, "injectedObject")
        webView.addJavascriptInterface(webView, "webView")

        webView.webViewClient = WebViewClient()
        return result
    }
}
