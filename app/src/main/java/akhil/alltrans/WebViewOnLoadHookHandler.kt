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

import android.webkit.WebView
import io.github.libxposed.api.XposedInterface

class WebViewOnLoadHookHandler : XposedInterface.Hooker {
    /**
     * Continues the hooked method and processes the associated WebView after page loading.
     *
     * @param chain The hook invocation chain.
     * @return The result of the hooked method.
     */
    override fun intercept(chain: XposedInterface.Chain): Any? {
        val result = chain.proceed()
        utils.debugLog("we are in onPageFinished in HookHandler!")

        val webView = chain.getArg(0) as WebView
        alltrans.virtWebViewOnLoad?.afterOnLoadMethod(webView)
        return result
    }
}
