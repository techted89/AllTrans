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
import android.content.Context.MODE_APPEND
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebView
import java.io.FileOutputStream

class VirtWebViewOnLoad : OriginalCallable {

    /**
     * Replaces matching text, input placeholders, and button values in the WebView with the translated string.
     *
     * @param translatedString The translated text to apply.
     * @param userData The WebView and original text associated with the translation.
     */
    override fun callOriginalMethod(translatedString: CharSequence, userData: Any) {
        val webHookUserData2 = userData as WebHookUserData2
        val webView = webHookUserData2.webView
        val originalString = utils.javaScriptEscape(webHookUserData2.stringArgs)
        val newString = utils.javaScriptEscape(translatedString.toString())
        if (newString == null || newString == originalString) {
            return
        }
        utils.debugLog("In callOriginalMethod webView. Trying to replace -$originalString-with-$newString")
        val script = """
            var AllTransPlaceholderTypes = {
                'date': 0,
                'datetime-local': 0,
                'email': 0,
                'month': 0,
                'number': 0,
                'password': 0,
                'tel': 0,
                'time': 0,
                'url': 0,
                'week': 0,
                'search': 0,
                'text': 0,
            };

            var AllTransInputTypes = {
              'button': 0,
              'reset': 0,
              'submit': 0,
            };

            function allTransGetAllTextNodes(tempDocument) {
              var result = [];
              var ignore = {
                'STYLE': 0,
                'SCRIPT': 0,
                'NOSCRIPT': 0,
                'IFRAME': 0,
                'OBJECT': 0,
              };
              (function scanSubTree(node) {
                if (node.tagName in ignore) {
                  return;
                }
                if (node.tagName && node.tagName.toLowerCase() == 'input' && (node.type in AllTransInputTypes || node.type in AllTransPlaceholderTypes)) {
                  result.push(node);
                }
                if (node.childNodes.length) {
                  for (var i = 0; i < node.childNodes.length; i++) {
                    scanSubTree(node.childNodes[i]);
                  }
                } else if (node.nodeType == 3 || node.nodeType == 1) {
                  result.push(node);
                }
              })(tempDocument);
              return result;
            }

            function allTransDoReplaceAllFinal(all) {
              for (var i = 0, max = all.length; i < max; i++) {
                if (all[i].tagName && all[i].tagName.toLowerCase() == 'input' && all[i].type in AllTransPlaceholderTypes) {
                  if (all[i].placeholder == "$originalString") {
                    all[i].placeholder = "$newString";
                  continue;
                  }
                }
                if (all[i].nodeType == 1 && all[i].childNodes.length == 0) {
                  if (all[i].nodeValue == "$originalString") {
                    all[i].nodeValue = "$newString";
                  }
                } else if (all[i].nodeType == 3 && all[i].nodeValue.trim() != "") {
                  if (all[i].nodeValue == "$originalString") {
                    all[i].nodeValue = "$newString";
                  }
                }
                if (all[i].tagName && all[i].tagName.toLowerCase() == 'input' && all[i].type in AllTransInputTypes) {
                  if (all[i].value == "$originalString") {
                    all[i].value = "$newString";
                  }
                }
              }
            }

            for (var j = 0; j < window.frames.length; j++) {
              all = allTransGetAllTextNodes(window.frames[j].document);
              allTransDoReplaceAllFinal(all);
            }

            all = allTransGetAllTextNodes(window.document);
            allTransDoReplaceAllFinal(all);
        """.trimIndent()

        myEvaluateJavaScript(webView, script)
    }

    /**
     * Injects JavaScript into the WebView to discover translatable text and input values
     * in the main document and its frames, including content added after page load.
     *
     * @param webView The WebView whose page should be scanned.
     * @throws Throwable If JavaScript injection or execution fails.
     */
    @SuppressLint("JavascriptInterface", "AddJavascriptInterface")
    @Throws(Throwable::class)
    fun afterOnLoadMethod(webView: WebView) {
        utils.debugLog("we are in onPageFinished!")

        val scriptFrames = "console.log(\"AllTrans: Frames is \"+window.frames.length)"
        myEvaluateJavaScript(webView, scriptFrames)

        val script = """
            console.log('AllTrans: JavaScript is Indeed Enabled');

            var AllTransPlaceholderTypes = {
                'date': 0,
                'datetime-local': 0,
                'email': 0,
                'month': 0,
                'number': 0,
                'password': 0,
                'tel': 0,
                'time': 0,
                'url': 0,
                'week': 0,
                'search': 0,
                'text': 0,
            };

            var AllTransInputTypes = {
                'button': 0,
                'reset': 0,
                'submit': 0,
            };

            function allTransGetAllTextNodes(tempDocument) {
                var result = [];
                var ignore = {
                    'STYLE': 0,
                    'SCRIPT': 0,
                    'NOSCRIPT': 0,
                    'IFRAME': 0,
                    'OBJECT': 0,
                };
                (function scanSubTree(node) {
                    if (node.tagName in ignore) {
                        return;
                    }
                    if (node.tagName && node.tagName.toLowerCase() == 'input' && (node.type in AllTransInputTypes || node.type in AllTransPlaceholderTypes)) {
                        result.push(node);
                    }
                    if (node.childNodes.length) {
                        for (var i = 0; i < node.childNodes.length; i++) {
                            scanSubTree(node.childNodes[i]);
                        }
                    } else if (node.nodeType == 3 || node.nodeType == 1) {
                        result.push(node);
                    }
                })(tempDocument);
                return result;
            }

            function allTransDoReplaceAll(all) {
                for (var i = 0, max = all.length; i < max; i++) {
                    if (all[i].tagName && all[i].tagName.toLowerCase() == 'input' && all[i].type in AllTransPlaceholderTypes) {
                        injectedObject.showLog(all[i].placeholder, webView);
                        continue;
                    }
                    if (all[i].nodeType == 1 && all[i].childNodes.length == 0) {
                        injectedObject.showLog(all[i].nodeValue, webView);
                    } else if (all[i].nodeType == 3 && all[i].nodeValue.trim() != '') {
                        injectedObject.showLog(all[i].nodeValue, webView);
                    }
                    if (all[i].tagName && all[i].tagName.toLowerCase() == 'input' && all[i].type in AllTransInputTypes) {
                        injectedObject.showLog(all[i].value, webView);
                    }
                }
            }

            function doAll() {
                for (var j = 0; j < window.frames.length; j++) {
                    all = allTransGetAllTextNodes(window.frames[j].document);
                    allTransDoReplaceAll(all);
                }

                all = allTransGetAllTextNodes(window.document);
                allTransDoReplaceAll(all);
                window.alreadyTranslating = false
            }

            MutationObserver = window.MutationObserver || window.WebKitMutationObserver;

            var observer = new MutationObserver(function(mutations, observer) {
                if (window.alreadyTranslating != true){
                    window.alreadyTranslating = true;
                    setTimeout(doAll, 500);
                }
            });

            observer.observe(document, {
              subtree: true,
              childList: true
            });
            setTimeout(doAll, ${PreferenceList.DelayWebView});
        """.trimIndent()

        myEvaluateJavaScript(webView, script)
    }

    /**
     * Processes text reported by a WebView for translation and applies cached translations when available.
     *
     * @param stringArgs The text recognized in the WebView.
     * @param webView The WebView containing the recognized text.
     */
    @JavascriptInterface
    fun showLog(stringArgs: String?, webView: WebView) {
        if (stringArgs == null) {
            return
        }
        utils.debugLog("in WebView Showlog $stringArgs")
        utils.debugLog("In Thread " + Thread.currentThread().id + " Recognized non-english string: $stringArgs")

        val getTranslate = GetTranslate()
        getTranslate.stringToBeTrans = stringArgs
        getTranslate.originalCallable = this
        getTranslate.userData = WebHookUserData2(webView, stringArgs)
        getTranslate.canCallOriginal = true

        if (SetTextHookHandler.isNotWhiteSpace(getTranslate.stringToBeTrans)) {

            val getTranslateToken = GetTranslateToken()
            getTranslateToken.getTranslate = getTranslate

            if (PreferenceList.Caching) {
                alltrans.cacheAccess.acquireUninterruptibly()
                if (alltrans.cache.containsKey(stringArgs) && alltrans.cache[stringArgs] != null) {
                    val translatedString = alltrans.cache[stringArgs]
                    utils.debugLog("In Thread " + Thread.currentThread().id + " found string in cache: " + stringArgs + " as " + translatedString)
                    alltrans.cacheAccess.release()

                    Handler(Looper.getMainLooper()).postDelayed({
                        callOriginalMethod(translatedString!!, getTranslate.userData!!)
                    }, PreferenceList.Delay.toLong())

                    return
                } else {
                    alltrans.cacheAccess.release()
                }
            }
            getTranslateToken.doAll()
        }
    }

    /**
     * Appends HTML content to the application's cached HTML page.
     *
     * @param html The HTML content to append.
     */
    @JavascriptInterface
    fun WriteHTML(html: String) {
        try {
            val fileOutputStream = alltrans.context!!.openFileOutput("HTMLPage", MODE_APPEND)
            alltrans.cacheAccess.acquireUninterruptibly()
            fileOutputStream.write(html.toByteArray())
            fileOutputStream.close()
            alltrans.cacheAccess.release()
        } catch (e: Throwable) {
            utils.debugLog("Exception while writing HTML$e")
        }
    }

    /**
     * Evaluates JavaScript in the specified web page.
     *
     * @param webView The web page in which to execute the script.
     * @param script The JavaScript source to evaluate.
     */
    fun myEvaluateJavaScript(webView: WebView, script: String) {
        webView.evaluateJavascript(script, object : ValueCallback<String> {
            override fun onReceiveValue(value: String?) {
                utils.debugLog("Got result of running js script as $value")
            }
        })
    }
}

class WebHookUserData2(val webView: WebView, val stringArgs: String)
