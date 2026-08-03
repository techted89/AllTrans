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
import android.app.ProgressDialog
import android.content.DialogInterface
import android.content.SharedPreferences
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.annotation.NonNull
import androidx.appcompat.app.AlertDialog
import androidx.preference.*
import com.google.android.gms.tasks.OnFailureListener
import com.google.android.gms.tasks.OnSuccessListener
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.text.Collator
import java.util.*

class GlobalPreferencesFragment : PreferenceFragmentCompat() {

    @SuppressLint("ApplySharedPref")
    private fun handleSubProviderChange() {
        val translatorProvider = findPreference<ListPreference>("TranslatorProvider")
        val sharedPreferences = preferenceManager.sharedPreferences
        assert(translatorProvider != null)
        var isNew = true
        if (sharedPreferences != null && sharedPreferences.contains("EnableYandex")) {
            val subscriptionKey1 = sharedPreferences.getString("SubscriptionKey", "Enter")
            if (subscriptionKey1 != null && !subscriptionKey1.startsWith("Enter") && subscriptionKey1 != getString(R.string.subKey_defaultValue)) {
                isNew = false
            }
        }

        if (!isNew && sharedPreferences != null) {
            if (sharedPreferences.getBoolean("EnableYandex", false)) {
                translatorProvider?.setValueIndex(2)
            } else {
                translatorProvider?.setValueIndex(1)
            }
            val editor = sharedPreferences.edit()
            editor.remove("EnableYandex")
            editor.commit()
        }
    }

    private fun handleProviderChange(translatorProviderSelected: String) {
        val translateFromLanguage = findPreference<ListPreference>("TranslateFromLanguage")
        val translateToLanguage = findPreference<ListPreference>("TranslateToLanguage")
        val subscriptionKey = findPreference<Preference>("SubscriptionKey")

        assert(translateFromLanguage != null)
        assert(translateToLanguage != null)
        assert(subscriptionKey != null)

        val nvidiaApiKey = findPreference<Preference>("NvidiaApiKey")

        when (translatorProviderSelected) {
            "y" -> {
                translateFromLanguage?.setEntries(R.array.languageNamesYandex)
                translateFromLanguage?.setEntryValues(R.array.languageCodesYandex)
                translateToLanguage?.setEntries(R.array.languageNamesYandex)
                translateToLanguage?.setEntryValues(R.array.languageCodesYandex)
                subscriptionKey?.setTitle(getString(R.string.subKey_yandex))
                subscriptionKey?.isEnabled = true
                nvidiaApiKey?.isEnabled = false
            }
            "m" -> {
                translateFromLanguage?.setEntries(R.array.languageNames)
                translateFromLanguage?.setEntryValues(R.array.languageCodes)
                translateToLanguage?.setEntries(R.array.languageNames)
                translateToLanguage?.setEntryValues(R.array.languageCodes)
                subscriptionKey?.setTitle(getString(R.string.subKey_micro))
                subscriptionKey?.isEnabled = true
                nvidiaApiKey?.isEnabled = false
            }
            "n" -> {
                // NVIDIA NIM provider
                translateFromLanguage?.setEntries(R.array.languageNamesGoogle)
                translateFromLanguage?.setEntryValues(R.array.languageCodesGoogle)
                translateToLanguage?.setEntries(R.array.languageNamesGoogle)
                translateToLanguage?.setEntryValues(R.array.languageCodesGoogle)
                subscriptionKey?.isEnabled = false
                nvidiaApiKey?.isEnabled = true
            }
            "p" -> {
                // Puter.js provider
                translateFromLanguage?.setEntries(R.array.languageNamesGoogle)
                translateFromLanguage?.setEntryValues(R.array.languageCodesGoogle)
                translateToLanguage?.setEntries(R.array.languageNamesGoogle)
                translateToLanguage?.setEntryValues(R.array.languageCodesGoogle)
                subscriptionKey?.isEnabled = false
                nvidiaApiKey?.isEnabled = false
            }
            else -> {
                // Google and other providers
                translateFromLanguage?.setEntries(R.array.languageNamesGoogle)
                translateFromLanguage?.setEntryValues(R.array.languageCodesGoogle)
                translateToLanguage?.setEntries(R.array.languageNamesGoogle)
                translateToLanguage?.setEntryValues(R.array.languageCodesGoogle)
                subscriptionKey?.isEnabled = false
                nvidiaApiKey?.isEnabled = false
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

    private fun updateNvidiaModelList(models: List<String>) {
        val nvidiaModelPref = findPreference<ListPreference>("NvidiaModel") ?: return
        val entries = models.toTypedArray()
        nvidiaModelPref.entries = entries
        nvidiaModelPref.entryValues = entries
        if (models.contains(nvidiaModelPref.value)) {
            // Keep current value
        } else if (models.isNotEmpty()) {
            nvidiaModelPref.value = models[0]
        }
    }

    private fun downloadModel(translateLanguageSelected: String, isFromLanguage: Boolean) {
        val translatorProvider1 = findPreference<ListPreference>("TranslatorProvider")
        assert(translatorProvider1 != null)
        val translatorProviderSelected1 = translatorProvider1?.value
        if (translatorProviderSelected1 != "g") {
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
        val preferenceManager = preferenceManager
        preferenceManager.sharedPreferencesName = "AllTransPref"
        addPreferencesFromResource(R.xml.preferences)

        handleSubProviderChange()
        val translatorProvider = findPreference<ListPreference>("TranslatorProvider")
        assert(translatorProvider != null)
        val translatorProviderSelected = translatorProvider?.value ?: "g"
        handleProviderChange(translatorProviderSelected)
        sortListPreferenceByEntries("TranslateFromLanguage")
        sortListPreferenceByEntries("TranslateToLanguage")

        translatorProvider?.setOnPreferenceChangeListener { _, newValue ->
            val provider = newValue as String
            handleProviderChange(provider)
            sortListPreferenceByEntries("TranslateFromLanguage")
            sortListPreferenceByEntries("TranslateToLanguage")
            true
        }

        // Initialize NVIDIA Models List dropdown on load
        val savedModels = NvidiaModelsManager.getSavedModels(requireContext())
        updateNvidiaModelList(savedModels)

        val reloadNvidia = findPreference<Preference>("ReloadNvidiaModels")
        reloadNvidia?.setOnPreferenceClickListener {
            val sharedPreferences = preferenceManager.sharedPreferences
            val apiKey = sharedPreferences?.getString("NvidiaApiKey", "") ?: ""
            val filterFree = sharedPreferences?.getBoolean("NvidiaFilterFree", true) ?: true

            if (apiKey.isEmpty()) {
                Toast.makeText(context, "Please enter your NVIDIA NIM API Key first!", Toast.LENGTH_LONG).show()
                return@setOnPreferenceClickListener true
            }

            val progressDialog = ProgressDialog(context)
            progressDialog.setMessage("Fetching models from NVIDIA NIM...")
            progressDialog.setCancelable(false)
            progressDialog.show()

            NvidiaModelsManager.fetchModels(apiKey, filterFree) { models ->
                Handler(Looper.getMainLooper()).post {
                    if (!isAdded) {
            NvidiaModelsManager.fetchModels(apiKey, filterFree) { models ->
                Handler(Looper.getMainLooper()).post {
                    if (!isAdded) return@post
                    progressDialog.dismiss()
                    if (models.isNotEmpty()) {
                        NvidiaModelsManager.saveModels(requireContext(), models)
                        updateNvidiaModelList(models)
                        Toast.makeText(context, "Successfully updated NVIDIA NIM models!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Failed to load models! Please check your API Key and connection.", Toast.LENGTH_LONG).show()
                    }
                }
            }
            true
        }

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
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        setTargetFragment(null, -1)
    }
}
