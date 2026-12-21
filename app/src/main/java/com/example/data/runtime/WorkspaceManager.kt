package com.example.data.runtime

import android.content.Context
import com.example.data.model.SandboxFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class WorkspaceManager(context: Context) {
    private val rootDir: File = File(context.filesDir, "dsh_workspace").apply {
        if (!exists()) mkdirs()
    }

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        val welcome = File(rootDir, "README.md")
        if (!welcome.exists()) {
            welcome.writeText(
                """
                # Amen Workspace

                Đây là thư mục sandbox cục bộ chạy trực tiếp trên thiết bị Android (`dsh_workspace/`).
                - Không cần PC hay server riêng.
                - Agent có thể đọc, tạo, sửa và liệt kê các file tại đây bằng các tool:
                  `workspace_list_files`, `workspace_read_file`, `workspace_write_file`, `workspace_delete_file`.
                - Hãy thử gõ lệnh `/files` trong tab Agent hoặc tạo file mới trong mục Lab → Files.
                """.trimIndent()
            )
        }
    }

    private fun resolveSafeFile(rawName: String): File {
        val sanitized = rawName
            .trim()
            .replace("\\", "/")
            .substringAfterLast("/")
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
            .trim()
            .ifBlank { "note_${System.currentTimeMillis()}.md" }
        val target = File(rootDir, sanitized).canonicalFile
        val rootCanonical = rootDir.canonicalFile
        require(target.path.startsWith(rootCanonical.path)) {
            "Invalid path outside sandbox workspace."
        }
        return target
    }

    suspend fun listFiles(): List<SandboxFile> = withContext(Dispatchers.IO) {
        rootDir.listFiles()
            ?.filter { it.isFile }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                SandboxFile(
                    name = file.name,
                    sizeBytes = file.length(),
                    lastModified = file.lastModified(),
                    extension = file.extension.lowercase(),
                )
            }
            ?: emptyList()
    }

    suspend fun readFile(name: String): String = withContext(Dispatchers.IO) {
        val file = resolveSafeFile(name)
        require(file.exists() && file.isFile) { "File not found: ${file.name}" }
        file.readText(Charsets.UTF_8)
    }

    suspend fun writeFile(name: String, content: String, append: Boolean = false): SandboxFile =
        withContext(Dispatchers.IO) {
            val file = resolveSafeFile(name)
            if (append && file.exists()) {
                file.appendText(content, Charsets.UTF_8)
            } else {
                file.writeText(content, Charsets.UTF_8)
            }
            SandboxFile(
                name = file.name,
                sizeBytes = file.length(),
                lastModified = file.lastModified(),
                extension = file.extension.lowercase(),
            )
        }

    suspend fun deleteFile(name: String): Boolean = withContext(Dispatchers.IO) {
        val file = resolveSafeFile(name)
        if (file.exists()) file.delete() else false
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        rootDir.listFiles()?.forEach { it.delete() }
        ensureSeeded()
    }
}
