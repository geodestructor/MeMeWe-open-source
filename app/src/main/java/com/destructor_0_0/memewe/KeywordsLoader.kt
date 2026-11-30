package com.destructor_0_0.memewe

import android.content.Context
import org.json.JSONObject

object KeywordsLoader {

    private var keywords: Map<String, List<String>> = emptyMap()

    fun load(context: Context) {
        if (keywords.isNotEmpty()) return // ya cargado

        val json = context.assets
            .open("keywords/keywords.json")
            .bufferedReader()
            .readText()

        val obj = JSONObject(json)
        val map = mutableMapOf<String, List<String>>()

        obj.keys().forEach { key ->
            val array = obj.getJSONArray(key)
            val list = mutableListOf<String>()
            for (i in 0 until array.length()) {
                list.add(array.getString(i))
            }
            map[key] = list
        }

        keywords = map
    }

    fun get(key: String): List<String> = keywords[key] ?: emptyList()

    fun matches(text: String, key: String): Boolean =
        get(key).any { text.contains(it) }
}