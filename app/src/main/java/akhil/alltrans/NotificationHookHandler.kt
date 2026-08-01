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

import android.app.Notification
import android.app.Notification.MessagingStyle.Message
import android.app.Person
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.util.Log
import androidx.annotation.RequiresApi
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.ArrayList
import java.util.Arrays
import java.util.Objects

class NotificationHookHandler : XposedInterface.Hooker, OriginalCallable {

    /**
     * Applies a translated notification string and invokes the original hooked method.
     *
     * @param translatedString The translated notification text.
     * @param userData The hook data containing the original method invocation context and source string.
     */
    override fun callOriginalMethod(translatedString: CharSequence, userData: Any) {
        val notificationHookUserData = userData as NotificationHookUserData
        val methodHookParam = notificationHookUserData.methodHookParam
        val originalString = notificationHookUserData.originalString
        val myMethod = methodHookParam.method as Method
        myMethod.isAccessible = true
        val myArgs = methodHookParam.args
        val notification = methodHookParam.args[methodHookParam.args.size - 1] as Notification

        if (translatedString != null) {
            changeText(notification, originalString, translatedString.toString())
        }
        try {
            utils.debugLog("In Thread " + Thread.currentThread().id + " Invoking original function " + methodHookParam.method.name)

            val invoker = alltrans.instance.getInvoker(myMethod)
            invoker.setType(io.github.libxposed.api.XposedInterface.Invoker.Type.ORIGIN)
            invoker.invoke(methodHookParam.thisObject, *myArgs)
        } catch (e: Throwable) {
            Log.e("AllTrans", "AllTrans: Got error in invoking method as : " + Log.getStackTraceString(e))
        }
    }

    companion object {
        /**
         * Replaces matching message text and sender values in a bundle array.
         *
         * @param bundles The bundle array to update, or `null`.
         * @param originalString The text value to replace.
         * @param translatedString The replacement text value.
         * @return The updated bundle array, or `null` when `bundles` is `null`.
         */
        @JvmStatic
        fun getMessagesFromBundleArray2(bundles: Array<Parcelable>?, originalString: String, translatedString: String): Array<Parcelable>? {
            if (bundles == null) {
                return null
            }
            for (i in bundles.indices) {
                val bundle = bundles[i] as? Bundle ?: continue
                if (bundle.containsKey("text") &&
                        bundle.getCharSequence("text") != null &&
                        bundle.getCharSequence("text").toString() == originalString) {
                    bundle.putCharSequence("text", translatedString)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val senderPerson = bundle.getParcelable<Person>("sender_person")
                    if (senderPerson != null && senderPerson.name == originalString) {
                        val newPerson = senderPerson.toBuilder().setName(translatedString).build()
                        bundle.putParcelable("sender_person", newPerson)
                    }
                }
                val senderName = bundle.getCharSequence("sender")
                if (senderName != null && senderName == originalString) {
                    bundle.putCharSequence("sender", translatedString)
                }
                bundles[i] = bundle
            }
            return bundles
        }
    }

    /**
     * Collects text and person names from a notification's extras for translation.
     *
     * @param notification The notification whose extra fields are inspected.
     * @return The text and person names found in the notification, or an empty array when no extras are available.
     */
    @RequiresApi(api = Build.VERSION_CODES.KITKAT)
    private fun getAllText(notification: Notification): Array<CharSequence> {
        val allNotificationText = ArrayList<CharSequence>()
        if (notification.extras == null) {
            return allNotificationText.toArray(arrayOfNulls<CharSequence>(0))
        }
        utils.debugLog("In Thread " + Thread.currentThread().id + " and it has extras " + notification.extras)

        var charseqs = arrayOf(
                Notification.EXTRA_TITLE,
                Notification.EXTRA_TITLE_BIG,
                Notification.EXTRA_TEXT,
                Notification.EXTRA_SUB_TEXT,
                Notification.EXTRA_INFO_TEXT,
                Notification.EXTRA_SUMMARY_TEXT)
        utils.debugLog(Arrays.toString(charseqs) + "")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            charseqs = Arrays.copyOf(charseqs, charseqs.size + 1)
            charseqs[charseqs.size - 1] = Notification.EXTRA_BIG_TEXT
            utils.debugLog(Arrays.toString(charseqs) + "")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            charseqs = Arrays.copyOf(charseqs, charseqs.size + 2)
            charseqs[charseqs.size - 2] = Notification.EXTRA_SELF_DISPLAY_NAME
            charseqs[charseqs.size - 1] = Notification.EXTRA_CONVERSATION_TITLE
            utils.debugLog(Arrays.toString(charseqs) + "")
        }
        for (key in charseqs) {
            val cs = notification.extras.getCharSequence(key)
            if (cs != null) {
                allNotificationText.add(cs)
            }
        }

        val charSeqArr = arrayOf(Notification.EXTRA_TEXT_LINES, Notification.EXTRA_PEOPLE)
        for (key in charSeqArr) {
            if (notification.extras.containsKey(key) && notification.extras.getCharSequenceArray(key) != null) {
                val array = notification.extras.getCharSequenceArray(key)
                if (array != null) {
                    allNotificationText.addAll(Arrays.asList(*array))
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (notification.extras.containsKey(Notification.EXTRA_MESSAGING_PERSON)) {
                val person = notification.extras.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON)
                if (person != null) {
                    val name = person.name
                    if (name != null) {
                        allNotificationText.add(name)
                    }
                }
            }
            if (notification.extras.containsKey(Notification.EXTRA_PEOPLE_LIST)) {
                val people = notification.extras.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
                if (people != null) {
                    for (person in people) {
                        val name = person.name
                        if (name != null) {
                            allNotificationText.add(name)
                        }
                    }
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            var messageArr = arrayOf(Notification.EXTRA_MESSAGES)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                messageArr = arrayOf(Notification.EXTRA_MESSAGES, Notification.EXTRA_HISTORIC_MESSAGES)
            }
            for (key in messageArr) {
                if (notification.extras.containsKey(key) && notification.extras.getParcelableArray(key) != null) {
                    val histMessages = notification.extras.getParcelableArray(key)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val messages = Message.getMessagesFromBundleArray(histMessages)
                        for (message in messages) {
                            if (message == null) {
                                continue
                            }
                            if (message.text != null) {
                                allNotificationText.add(message.text)
                            }
                            val sp = message.senderPerson
                            if (sp != null) {
                                val name = sp.name
                                if (name != null) {
                                    allNotificationText.add(name)
                                }
                            }
                        }
                    }
                }
            }
        }
        return allNotificationText.toArray(arrayOfNulls<CharSequence>(0))
    }

    /**
     * Replaces matching text and sender names throughout a notification's extras.
     *
     * @param notification The notification whose extra values are updated.
     * @param originalString The text or name to replace.
     * @param translatedString The replacement text or name.
     */
    @RequiresApi(api = Build.VERSION_CODES.KITKAT)
    private fun changeText(notification: Notification, originalString: String, translatedString: String) {
        utils.debugLog("In Thread " + Thread.currentThread().id + " and it has extras " + notification.extras)

        var charseqs = arrayOf(
                Notification.EXTRA_TITLE,
                Notification.EXTRA_TITLE_BIG,
                Notification.EXTRA_TEXT,
                Notification.EXTRA_SUB_TEXT,
                Notification.EXTRA_INFO_TEXT,
                Notification.EXTRA_SUMMARY_TEXT)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            charseqs = Arrays.copyOf(charseqs, charseqs.size + 1)
            charseqs[charseqs.size - 1] = Notification.EXTRA_BIG_TEXT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            charseqs = Arrays.copyOf(charseqs, charseqs.size + 2)
            charseqs[charseqs.size - 2] = Notification.EXTRA_SELF_DISPLAY_NAME
            charseqs[charseqs.size - 1] = Notification.EXTRA_CONVERSATION_TITLE
        }
        for (key in charseqs) {
            val cs = notification.extras.getCharSequence(key)
            if (cs != null) {
                if (Objects.equals(cs.toString(), originalString)) {
                    notification.extras.putCharSequence(key, translatedString)
                }
            }
        }

        val charSeqArr = arrayOf(Notification.EXTRA_TEXT_LINES, Notification.EXTRA_PEOPLE)
        for (key in charSeqArr) {
            if (notification.extras.containsKey(key) && notification.extras.getCharSequenceArray(key) != null) {
                val textList = notification.extras.getCharSequenceArray(key) ?: continue
                val newTextList = ArrayList<CharSequence>()
                for (charSequence in textList) {
                    if (Objects.equals(charSequence.toString(), originalString)) {
                        newTextList.add(translatedString)
                    } else {
                        newTextList.add(charSequence)
                    }
                }
                notification.extras.putCharSequenceArray(key, newTextList.toArray(arrayOfNulls<CharSequence>(0)))
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (notification.extras.containsKey(Notification.EXTRA_MESSAGING_PERSON)) {
                val person = notification.extras.getParcelable<Person>(Notification.EXTRA_MESSAGING_PERSON)
                if (person != null) {
                    if (Objects.equals(person.name, originalString)) {
                        val newPerson = person.toBuilder().setName(translatedString).build()
                        notification.extras.putParcelable(Notification.EXTRA_MESSAGING_PERSON, newPerson)
                    }
                }
            }
            if (notification.extras.containsKey(Notification.EXTRA_PEOPLE_LIST)) {
                val people = notification.extras.getParcelableArrayList<Person>(Notification.EXTRA_PEOPLE_LIST)
                val newPeople = ArrayList<Person>()
                if (people != null) {
                    for (person in people) {
                        if (Objects.equals(person.name, originalString)) {
                            val newPerson = person.toBuilder().setName(translatedString).build()
                            newPeople.add(newPerson)
                        } else {
                            newPeople.add(person)
                        }
                    }
                    notification.extras.putParcelableArrayList(Notification.EXTRA_PEOPLE_LIST, newPeople)
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            var messageArr = arrayOf(Notification.EXTRA_MESSAGES)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                messageArr = arrayOf(Notification.EXTRA_MESSAGES, Notification.EXTRA_HISTORIC_MESSAGES)
            }
            for (key in messageArr) {
                if (notification.extras.containsKey(key) && notification.extras.getParcelableArray(key) != null) {
                    val histMessages = notification.extras.getParcelableArray(key)
                    val newmessages = getMessagesFromBundleArray2(histMessages as? Array<Parcelable>, originalString, translatedString)
                    notification.extras.putParcelableArray(key, newmessages)
                }
            }
        }
    }

    /**
     * Intercepts a notification, invokes the original method, and schedules translations for its text.
     *
     * @return Always `null`.
     */
    override fun intercept(chain: XposedInterface.Chain): Any? {
        utils.debugLog("Notification : in notificationhook ")
        val args = chain.args.toTypedArray()
        val notification = args[args.size - 1] as Notification
        val methodHookParam = MyMethodHookParam(chain.executable as Method, chain.thisObject, args)
        val userDataOut = NotificationHookUserData(methodHookParam, "")
        callOriginalMethod("", userDataOut)

        val allNotificationTexts = getAllText(notification)

        for (text in allNotificationTexts) {
            if (text == null || !SetTextHookHandler.isNotWhiteSpace(text.toString())) {
                continue
            }
            val stringArgs = text.toString()
            utils.debugLog("In Thread " + Thread.currentThread().id + " Recognized non-english string: $stringArgs")
            val userData = NotificationHookUserData(methodHookParam, text.toString())

            alltrans.cacheAccess.acquireUninterruptibly()
            if (PreferenceList.Caching && alltrans.cache.containsKey(stringArgs)) {
                val translatedString = alltrans.cache[stringArgs]
                utils.debugLog("In Thread " + Thread.currentThread().id + " found string in cache: " + stringArgs + " as " + translatedString)
                alltrans.cacheAccess.release()
                if (translatedString != null) {
                    callOriginalMethod(translatedString, userData)
                }
                continue
            } else {
                alltrans.cacheAccess.release()
            }

            val getTranslate = GetTranslate()
            getTranslate.stringToBeTrans = stringArgs
            getTranslate.originalCallable = this
            getTranslate.userData = userData
            getTranslate.canCallOriginal = true
            val getTranslateToken = GetTranslateToken()
            getTranslateToken.getTranslate = getTranslate
            getTranslateToken.doAll()
        }
        return null
    }
}

class NotificationHookUserData(val methodHookParam: MyMethodHookParam, val originalString: String)
