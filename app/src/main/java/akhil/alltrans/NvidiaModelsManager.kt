/*
 * Copyright 2024 Akhil Kedia
 * This file is part of AllTrans.
 */

package akhil.alltrans

import android.content.Context
import android.util.Log
import okhttp3.*
import org.json.JSONObject
import java.io.IOException

object NvidiaModelsManager {
    private val client = OkHttpClient()

    @JvmStatic
    fun fetchModels(apiKey: String, filterFree: Boolean, callback: (List<String>) -> Unit) {
        val request = Request.Builder()
            .url("https://integrate.api.nvidia.com/v1/models")
            .get()
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Accept", "application/json")
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                utils.debugLog("Failed to fetch NVIDIA NIM models: ${e.message}")
                callback(emptyList())
            }

            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string()
                response.body?.close()
                if (!response.isSuccessful || body.isNullOrEmpty()) {
                    utils.debugLog("NVIDIA NIM API error: ${response.code} / ${response.message}")
                    callback(emptyList())
                    return
                }

                try {
                    val json = JSONObject(body)
                    val data = json.getJSONArray("data")
                    val modelsList = ArrayList<String>()
                    for (i in 0 until data.length()) {
                        val modelObj = data.getJSONObject(i)
                        val id = modelObj.getString("id")

                        if (filterFree) {
                            // Filter popular free/evaluation-tier/efficient models
                            val idLower = id.toLowerCase()
                            if (idLower.contains("8b") || idLower.contains("70b") || idLower.contains("51b") ||
                                idLower.contains("nemotron") || idLower.contains("instruct") || idLower.contains("chat")) {
                                if (!idLower.contains("405b")) {
                                    modelsList.add(id)
                                }
                            }
                        } else {
                            modelsList.add(id)
                        }
                    }
                    utils.debugLog("Fetched ${modelsList.size} NVIDIA models successfully!")
                    callback(modelsList)
                } catch (e: Exception) {
                    utils.debugLog("Failed to parse NVIDIA NIM models: ${e.message}")
                    callback(emptyList())
                }
            }
        })
    }

    @JvmStatic
    fun saveModels(context: Context, models: List<String>) {
        val sharedPreferences = context.getSharedPreferences("AllTransPref", Context.MODE_PRIVATE)
        val gson = com.google.gson.Gson()
        val json = gson.toJson(models)
        sharedPreferences.edit().putString("nvidia_models_list", json).apply()
    }

    @JvmStatic
    fun getSavedModels(context: Context): List<String> {
        val sharedPreferences = context.getSharedPreferences("AllTransPref", Context.MODE_PRIVATE)
        val json = sharedPreferences.getString("nvidia_models_list", null) ?: return listOf("meta/llama-3.1-8b-instruct")
        return try {
            val type = object : com.google.gson.reflect.TypeToken<List<String>>() {}.type
            com.google.gson.Gson().fromJson(json, type)
        } catch (e: Exception) {
            listOf("meta/llama-3.1-8b-instruct")
        }
    }
}
