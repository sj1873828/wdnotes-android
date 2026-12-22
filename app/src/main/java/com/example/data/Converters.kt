package com.example.data

import androidx.room.TypeConverter
import org.json.JSONArray

class Converters {
    @TypeConverter
    fun fromTagsList(tags: List<String>?): String {
        if (tags == null) return "[]"
        val array = JSONArray()
        tags.forEach { array.put(it) }
        return array.toString()
    }

    @TypeConverter
    fun toTagsList(data: String?): List<String> {
        if (data.isNullOrBlank()) return emptyList()
        val list = mutableListOf<String>()
        try {
            val array = JSONArray(data)
            for (i in 0 until array.length()) {
                list.add(array.getString(i))
            }
        } catch (_: Exception) {
            // Fallback for simple comma separated strings
            list.addAll(data.split(",").map { it.trim() }.filter { it.isNotEmpty() })
        }
        return list
    }
}
