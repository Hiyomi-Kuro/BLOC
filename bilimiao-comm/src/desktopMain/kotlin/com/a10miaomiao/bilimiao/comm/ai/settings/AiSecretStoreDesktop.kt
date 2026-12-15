package com.a10miaomiao.bilimiao.comm.ai.settings

import com.a10miaomiao.bilimiao.comm.platform.PlatformProviders
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import java.util.Base64

/**
 * 桌面端安全存储：保存在应用私有目录，尽量限制为当前用户可读写。
 *
 * 桌面 JVM 没有与 Android Keystore 等价的系统安全存储；此实现避免把 Key 写入
 * 普通设置文件、日志或备份。桌面端用户应自行保护本机账户与目录权限。
 */
private class DesktopAiSecretStore(
    private val baseDir: File,
) : AiSecretStore {

    private val dir: File
        get() = File(baseDir, ".ai_secrets").apply { mkdirs() }

    private fun fileFor(alias: String): File =
        File(dir, alias.replace(Regex("[^A-Za-z0-9_.-]"), "_") + ".dat")

    override fun read(alias: String): String? {
        val file = fileFor(alias)
        if (!file.exists()) return null
        return runCatching {
            val encoded = file.readText().trim()
            String(Base64.getDecoder().decode(encoded))
        }.getOrNull()
    }

    override fun write(alias: String, value: String) {
        val file = fileFor(alias)
        file.writeText(Base64.getEncoder().encodeToString(value.toByteArray()))
        runCatching {
            Files.setPosixFilePermissions(
                file.toPath(),
                PosixFilePermissions.fromString("rw-------"),
            )
        }
    }

    override fun delete(alias: String) {
        val file = fileFor(alias)
        if (file.exists()) file.delete()
    }
}

actual fun createAiSecretStore(): AiSecretStore {
    val context = PlatformProviders.context
    return DesktopAiSecretStore(File(context.filesDirPath))
}
