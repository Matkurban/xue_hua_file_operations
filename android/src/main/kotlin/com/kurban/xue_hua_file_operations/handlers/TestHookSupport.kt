package com.kurban.xue_hua_file_operations.handlers

import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel.Result
import java.io.File
import java.io.FileNotFoundException
import kotlin.concurrent.thread

/**
 * Automated dialog test hooks (no-op unless env var or `/data/local/tmp/<NAME>` is set).
 */
internal class TestHookSupport(
    private val postToMain: (Runnable) -> Unit,
) {

    private fun testHook(name: String): String? {
        System.getenv(name)?.takeIf { it.isNotEmpty() }?.let { return it }
        return try {
            val f = File(TEST_HOOK_DIR, name)
            if (f.canRead()) f.readText().trim().takeIf { it.isNotEmpty() } else null
        } catch (_: Exception) {
            null
        }
    }

    private fun testHookIsCancel(value: String): Boolean =
        value.equals("CANCEL", ignoreCase = false)

    private fun splitColonPaths(value: String): List<String> =
        value.split(':').map { it.trim() }.filter { it.isNotEmpty() }

    private fun fileMapFromPath(path: String, withData: Boolean): Map<String, Any?> {
        val file = File(path)
        if (!file.exists()) {
            throw FileNotFoundException("Hook file not found: $path")
        }
        val bytes = if (withData) file.readBytes() else null
        val size = if (withData) (bytes?.size?.toLong() ?: file.length()) else file.length()
        return mapOf(
            "name" to file.name,
            "size" to size,
            "path" to file.absolutePath,
            "bytes" to bytes,
            "identifier" to "file://${file.absolutePath}",
        )
    }

    fun tryPickHook(
        multiple: Boolean,
        withData: Boolean,
        maxFiles: Int?,
        result: Result,
    ): Boolean {
        var hook = if (multiple) testHook(TEST_PICK_FILES) else testHook(TEST_PICK_FILE)
        if (multiple && hook == null) hook = testHook(TEST_PICK_FILE)
        if (hook == null) return false
        if (testHookIsCancel(hook)) {
            result.success(null)
            return true
        }
        val paths = splitColonPaths(hook)
        if (paths.isEmpty()) {
            result.success(null)
            return true
        }
        try {
            if (!multiple) {
                result.success(mapOf("file" to fileMapFromPath(paths[0], withData)))
                return true
            }
            if (maxFiles != null && paths.size > maxFiles) {
                result.error(
                    "too_many_files",
                    "Selected ${paths.size} files but maxFiles is $maxFiles",
                    mapOf("selected" to paths.size, "maxFiles" to maxFiles),
                )
                return true
            }
            val files = paths.map { fileMapFromPath(it, withData) }
            result.success(mapOf("files" to files))
            return true
        } catch (e: Exception) {
            result.error("io_error", e.message, null)
            return true
        }
    }

    fun tryPickDirHook(result: Result): Boolean {
        val hook = testHook(TEST_PICK_DIR) ?: return false
        if (testHookIsCancel(hook)) {
            result.success(null)
            return true
        }
        val dir = File(hook)
        if (!dir.exists() || !dir.isDirectory) {
            result.error("not_found", "Hook directory not found: $hook", null)
            return true
        }
        result.success(
            mapOf(
                "path" to dir.absolutePath,
                "name" to dir.name,
                "identifier" to "file://${dir.absolutePath}",
            ),
        )
        return true
    }

    fun trySaveHook(call: MethodCall, result: Result): Boolean {
        val hook = testHook(TEST_SAVE_FILE) ?: return false
        if (testHookIsCancel(hook)) {
            result.success(null)
            return true
        }
        val fileName = call.argument<String>("fileName") ?: "file"
        val bytes = call.argument<ByteArray>("bytes")
        val sourcePath = call.argument<String>("sourcePath")
        if (bytes == null && sourcePath.isNullOrEmpty()) {
            result.error("invalid_args", "Either bytes or sourcePath must be provided", null)
            return true
        }
        thread {
            try {
                val dest = File(hook)
                dest.parentFile?.mkdirs()
                if (bytes != null) {
                    dest.writeBytes(bytes)
                } else {
                    val source = File(sourcePath!!)
                    if (!source.exists()) throw FileNotFoundException("File not found: $sourcePath")
                    source.inputStream().use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                postToMain(Runnable {
                    result.success(mapOf("path" to dest.absolutePath, "name" to fileName))
                })
            } catch (e: FileNotFoundException) {
                postToMain(Runnable { result.error("not_found", e.message, null) })
            } catch (e: Exception) {
                postToMain(Runnable { result.error("io_error", e.message, null) })
            }
        }
        return true
    }

    fun tryOpenHook(path: String?, identifier: String?, result: Result): Boolean {
        val hook = testHook(TEST_OPEN_FILE) ?: return false
        if (hook != "skip") return false
        val candidate = when {
            !path.isNullOrEmpty() -> path
            !identifier.isNullOrEmpty() && identifier.startsWith("file://") ->
                identifier.removePrefix("file://")

            !identifier.isNullOrEmpty() && !identifier.contains("://") -> identifier
            else -> null
        }
        if (candidate.isNullOrEmpty()) {
            result.error("invalid_args", "Either path or identifier must be provided", null)
            return true
        }
        if (!File(candidate).exists()) {
            result.error("not_found", "File not found: $candidate", null)
            return true
        }
        result.success(true)
        return true
    }

    companion object {
        private const val TEST_PICK_FILE = "XUE_HUA_TEST_PICK_FILE"
        private const val TEST_PICK_FILES = "XUE_HUA_TEST_PICK_FILES"
        private const val TEST_PICK_DIR = "XUE_HUA_TEST_PICK_DIR"
        private const val TEST_SAVE_FILE = "XUE_HUA_TEST_SAVE_FILE"
        private const val TEST_OPEN_FILE = "XUE_HUA_TEST_OPEN_FILE"
        private const val TEST_HOOK_DIR = "/data/local/tmp"
    }
}
