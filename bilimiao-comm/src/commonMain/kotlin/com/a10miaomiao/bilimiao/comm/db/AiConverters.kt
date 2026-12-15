package com.a10miaomiao.bilimiao.comm.db

import androidx.room.TypeConverter
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class AiConverters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun tagsToString(value: List<String>): String =
        json.encodeToString(ListSerializer(String.serializer()), value)

    @TypeConverter
    fun stringToTags(value: String): List<String> =
        runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), value)
        }.getOrDefault(emptyList())
}
