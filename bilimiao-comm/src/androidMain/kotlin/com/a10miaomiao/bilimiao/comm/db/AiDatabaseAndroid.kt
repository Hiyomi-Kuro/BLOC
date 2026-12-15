package com.a10miaomiao.bilimiao.comm.db

import android.app.Application
import androidx.room.Room
import com.a10miaomiao.bilimiao.comm.platform.PlatformProviders

actual fun createAiDatabase(): AiDatabase {
    val app = PlatformProviders.context.platformContext as Application
    val dbFile = app.filesDir.resolve("ai_knowledge_db")
    return Room.databaseBuilder<AiDatabase>(
        context = app,
        name = dbFile.absolutePath,
    ).build()
}
