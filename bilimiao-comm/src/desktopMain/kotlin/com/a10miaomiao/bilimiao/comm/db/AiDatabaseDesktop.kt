package com.a10miaomiao.bilimiao.comm.db

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.a10miaomiao.bilimiao.comm.platform.PlatformProviders
import java.io.File

actual fun createAiDatabase(): AiDatabase {
    val dbFile = File(PlatformProviders.context.filesDirPath, "ai_knowledge_db")
    return Room.databaseBuilder<AiDatabase>(
        name = dbFile.absolutePath,
    ).setDriver(BundledSQLiteDriver()).build()
}
