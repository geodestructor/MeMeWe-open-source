package com.destructor_0_0.memewe

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object LocalLevelsService {
    private const val TAG = "LocalLevelsService"
    private const val ROOT = "levels"

    suspend fun listFiles(context: Context, folder: String): List<String> = withContext(Dispatchers.IO) {
        try {
            val text = context.assets.open("$ROOT/index.json").bufferedReader().use { it.readText() }
            val arr = JSONObject(text).optJSONArray(folder) ?: return@withContext emptyList<String>()
            List(arr.length()) { arr.getString(it) }
        } catch (e: Exception) {
            Log.e(TAG, "Error leyendo index.json: ${e.message}")
            emptyList()
        }
    }

    suspend fun readSwe(context: Context, folder: String, fileName: String): String? = withContext(Dispatchers.IO) {
        try {
            context.assets.open("$ROOT/$folder/$fileName").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            Log.e(TAG, "Error leyendo $folder/$fileName: ${e.message}")
            null
        }
    }
}