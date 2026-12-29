/*
 * PatchworkToolbox — recent box-file imports (added on top of Lumina
 * Client, GPL-3.0-or-later; UNTESTED on device).
 *
 * Imported .txt/.lua content is cached in app-private storage
 * (filesDir/patchwork_boxes) so a box can be reloaded with one tap
 * without picking the file again. Only the file name + text are
 * kept; nothing leaves the device.
 */
package com.project.lumina.client.game.module.impl.misc.toolbox

import com.project.lumina.client.application.AppContext
import java.io.File

object BoxFileStore {

    data class RecentBox(
        val displayName: String,
        val savedAtMillis: Long,
        val file: File
    )

    private const val MAX_RECENT = 30
    private const val SEPARATOR = "__"

    private fun dir(): File =
        File(AppContext.instance.filesDir, "patchwork_boxes").apply { mkdirs() }

    /** Save (or refresh) an import; returns the updated recent list. */
    fun save(displayName: String, content: String): List<RecentBox> {
        val safe = displayName.replace(Regex("[/\\\\:*?\"<>|]"), "_")
            .ifBlank { "盒子文件" }
        // Same display name replaces the older cache entry.
        list().filter { it.displayName == safe }.forEach { it.file.delete() }
        val file = File(dir(), "${System.currentTimeMillis()}$SEPARATOR$safe")
        runCatching { file.writeText(content, Charsets.UTF_8) }
        val all = list()
        all.drop(MAX_RECENT).forEach { it.file.delete() }
        return list()
    }

    fun list(): List<RecentBox> {
        val files = dir().listFiles()?.filter { it.isFile } ?: return emptyList()
        return files.mapNotNull { file ->
            val idx = file.name.indexOf(SEPARATOR)
            if (idx <= 0) return@mapNotNull null
            val millis = file.name.substring(0, idx).toLongOrNull()
                ?: return@mapNotNull null
            RecentBox(file.name.substring(idx + SEPARATOR.length), millis, file)
        }.sortedByDescending { it.savedAtMillis }
    }

    fun read(box: RecentBox): String? =
        runCatching { box.file.readText(Charsets.UTF_8) }.getOrNull()

    fun delete(box: RecentBox): List<RecentBox> {
        box.file.delete()
        return list()
    }
}
