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

import android.app.ProgressDialog
import android.content.Context
import android.content.DialogInterface
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.annotation.NonNull
import androidx.appcompat.app.AlertDialog
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import com.google.android.gms.tasks.OnFailureListener
import com.google.android.gms.tasks.OnSuccessListener
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.text.Collator
import java.util.*

class LocalPreferenceFragment : PreferenceFragmentCompat() {
    @JvmField var applicationInfo: ApplicationInfo? = null
    private var settings: SharedPreferences? = null

    private fun handleProviderChange(translatorProviderSelected: String) {
        val translateFromLanguage = findPreference<ListPreference>("TranslateFromLanguage")
        val translateToLanguage = findPreference<ListPreference>("TranslateToLanguage")
        assert(translateFromLanguage != null)
        assert(translateToLanguage != null)

        when (translatorProviderSelected) {
            "y" -> {
                translateFromLanguage?.setEntries(R.array.languageNamesYandex)
                translateFromLanguage?.setEntryValues(R.array.languageCodesYandex)
                translateToLanguage?.setEntries(R.array.languageNamesYandex)
                translateToLanguage?.setEntryValues(R.array.languageCodesYandex)
            }
            "m" -> {
                translateFromLanguage?.setEntries(R.array.languageNames)
                translateFromLanguage?.setEntryValues(R.array.languageCodes)
                translateToLanguage?.setEntries(R.array.languageNames)
                translateToLanguage?.setEntryValues(R.array.languageCodes)
            }
            else -> {
                translateFromLanguage?.setEntries(R.array.languageNamesGoogle)
                translateFromLanguage?.setEntryValues(R.array.languageCodesGoogle)
                translateToLanguage?.setEntries(R.array.languageNamesGoogle)
                translateToLanguage?.setEntryValues(R.array.languageCodesGoogle)
            }
        }
    }

    private fun sortListPreferenceByEntries(preferenceKey: String) {
        val preference = findPreference<ListPreference>(preferenceKey) ?: return
        val labels = Arrays.asList(*preference.entries).iterator()
        val keys = Arrays.asList(*preference.entryValues).iterator()
        val sortRules = Collator.getInstance(resources.configuration.locale)
        sortRules.strength = Collator.PRIMARY
        val sorter = TreeMap<CharSequence, CharSequence> { o1, o2 -> sortRules.compare(o1.toString(), o2.toString()) }
        var size = 0
        while (labels.hasNext() && keys.hasNext()) {
            sorter[labels.next()] = keys.next()
            size++
        }
        val sortedLabels = arrayOfNulls<CharSequence>(size)
        val sortedValues = arrayOfNulls<CharSequence>(size)
        val entryIterator = sorter.entries.iterator()
        if (entryIterator.hasNext()) {
            for (i in 0 until size) {
                val entry = entryIterator.next()
                sortedLabels[i] = entry.key
                sortedValues[i] = entry.value
            }
        }
        preference.entries = sortedLabels
        preference.entryValues = sortedValues
    }

    private fun downloadModel(translateLanguageSelected: String, isFromLanguage: Boolean) {
        settings = requireContext().getSharedPreferences("AllTransPref", Context.MODE_PRIVATE)
        val translatorProvider = settings?.getString("TranslatorProvider", "g") ?: "g"
        if (translatorProvider != "g") {
            return
        }
        utils.debugLog("Downloading Translation model for Language $translateLanguageSelected isFromLanguage $isFromLanguage")
        val sourceLanguage: String
        val targetLanguage: String
        if (isFromLanguage) {
            sourceLanguage = translateLanguageSelected
            targetLanguage = TranslateLanguage.ENGLISH
        } else {
            sourceLanguage = TranslateLanguage.ENGLISH
            targetLanguage = translateLanguageSelected
        }
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceLanguage)
            .setTargetLanguage(targetLanguage)
            .build()
        val englishGermanTranslator = Translation.getClient(options)

        val adb = AlertDialog.Builder(requireContext())
        adb.setMessage(R.string.ask_download)
        adb.setPositiveButton(R.string.download_now) { dialogInterface, _ ->
            val dialog = ProgressDialog(context)
            dialog.setMessage(getString(R.string.downloading))
            dialog.setIndeterminate(true)
            dialog.setCancelable(false)
            dialog.show()

            englishGermanTranslator.downloadModelIfNeeded()
                .addOnSuccessListener {
                    utils.debugLog("Successfully Downloaded Translation model!")
                    dialogInterface.dismiss()
                    dialog.dismiss()
                    Toast.makeText(context, R.string.download_sucess, Toast.LENGTH_SHORT).show()
                }
                .addOnFailureListener { e ->
                    utils.debugLog("Could not Downloaded Translation model!")
                    utils.debugLog("Downloaded error - " + Log.getStackTraceString(e))
                    dialogInterface.dismiss()
                    dialog.dismiss()
                    Toast.makeText(context, R.string.download_failure, Toast.LENGTH_SHORT).show()
                }
        }
        adb.setNegativeButton(R.string.cancel) { dialogInterface, _ ->
            dialogInterface.dismiss()
        }
        adb.show()
    }

    override fun onCreatePreferences(bundle: Bundle?, rootKey: String?) {
        settings = requireActivity().getSharedPreferences("AllTransPref", Context.MODE_PRIVATE)
        val appInfo = applicationInfo
        if (appInfo == null) {
            val context = context
            val text = getString(R.string.wut_why_null)
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            return
        }
        val preferenceManager = preferenceManager
        preferenceManager.sharedPreferencesName = appInfo.packageName

        utils.debugLog("Is it enabled for package ${appInfo.packageName} answer - ${settings?.contains(appInfo.packageName)}")
        if (settings?.contains(appInfo.packageName) == true) {
            preferenceManager.sharedPreferences?.edit()?.putBoolean("LocalEnabled", true)?.apply()
        } else {
            preferenceManager.sharedPreferences?.edit()?.putBoolean("LocalEnabled", false)?.apply()
        }
        addPreferencesFromResource(R.xml.perappprefs)

        val translatorProvider = settings?.getString("TranslatorProvider", "g") ?: "g"
        handleProviderChange(translatorProvider)
        sortListPreferenceByEntries("TranslateFromLanguage")
        sortListPreferenceByEntries("TranslateToLanguage")

        val translateFromLanguage = findPreference<ListPreference>("TranslateFromLanguage")
        val translateToLanguage = findPreference<ListPreference>("TranslateToLanguage")
        assert(translateFromLanguage != null)
        assert(translateToLanguage != null)
        translateFromLanguage?.setOnPreferenceChangeListener { _, newValue ->
            val translateLanguageSelected = newValue as String
            downloadModel(translateLanguageSelected, true)
            true
        }
        translateToLanguage?.setOnPreferenceChangeListener { _, newValue ->
            val translateLanguageSelected = newValue as String
            downloadModel(translateLanguageSelected, false)
            true
        }

        val clearCache = findPreference<Preference>("ClearCache")
        assert(clearCache != null)
        clearCache?.setOnPreferenceClickListener { preference ->
            preferenceManager.sharedPreferences?.edit()?.putString("ClearCacheTime", System.currentTimeMillis().toString())?.apply()

            val context = preference.context
            val text = getString(R.string.clear_cache_success)
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
            false
        }

        val localEnabled = findPreference<Preference>("LocalEnabled")
        assert(localEnabled != null)
        localEnabled?.setOnPreferenceChangeListener { _, newValue ->
            val localEnabledBool = newValue as Boolean
            if (localEnabledBool) {
                settings?.edit()?.putBoolean(appInfo.packageName, true)?.apply()
            } else {
                settings?.edit()?.remove(appInfo.packageName)?.apply()
            }
            true
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        setTargetFragment(null, -1)
    }
}
