/*
 * PatchworkToolbox — box-file folder (added on top of Lumina
 * Client, GPL-3.0-or-later; UNTESTED on device).
 *
 * The user picks one folder once through the system folder picker
 * (ACTION_OPEN_DOCUMENT_TREE). The tree URI is kept with a
 * persistable read permission, so reopening the panel lists every
 * .txt/.lua box file in that folder (subfolders included) as a
 * scrollable list, like the old Toolbox "添加" popup — no picking
 * files one by one. File contents are only parsed as data by
 * BoxFileParser; Lua code is never executed.
 */
package com.project.lumina.client.game.module.impl.misc.toolbox

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.project.lumina.client.application.AppContext

object BoxFolderStore {

    data class BoxFolderFile(
        val displayName: String,
        val uriString: String,
        val sizeBytes: Long,
        val modifiedMillis: Long,
        /** Path inside the chosen folder, "" for top level. */
        val relativeDir: String
    )

    data class ScanResult(
        val folderName: String,
        val files: List<BoxFolderFile>,
        val truncated: Boolean,
        val error: String?
    )

    private const val PREFS = "patchwork_box_folder"
    private const val KEY_TREE_URI = "tree_uri"
    private const val KEY_FOLDER_NAME = "folder_name"

    /** Recursion / listing caps so a huge folder cannot hang the panel. */
    const val MAX_DEPTH = 6
    const val MAX_FILES = 2000
    private const val MAX_ENTRIES_SCANNED = 20000
    const val MAX_FILE_BYTES = 8 * 1024 * 1024

    private fun prefs() =
        AppContext.instance.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun savedTreeUri(): Uri? =
        prefs().getString(KEY_TREE_URI, null)?.let { Uri.parse(it) }

    fun savedFolderName(): String? = prefs().getString(KEY_FOLDER_NAME, null)

    fun saveFolder(treeUri: Uri, folderName: String?) {
        prefs().edit()
            .putString(KEY_TREE_URI, treeUri.toString())
            .putString(KEY_FOLDER_NAME, folderName)
            .apply()
    }

    fun clearFolder() {
        savedTreeUri()?.let { uri ->
            runCatching {
                AppContext.instance.contentResolver
                    .releasePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
            }
        }
        prefs().edit().clear().apply()
    }

    /** True while the persisted read grant for [uri] is still held. */
    fun hasPersistedPermission(uri: Uri): Boolean =
        AppContext.instance.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }

    fun isBoxFileName(name: String): Boolean {
        val lower = name.lowercase()
        // Covers .txt, .lua and combos like 魔鬼自制套盒盒qwq3.0.lua.txt
        return lower.endsWith(".txt") || lower.endsWith(".lua")
    }

    /**
     * Recursively list box files under [treeUri]. Blocking IO; call
     * from a background thread. Sorted by file name (case-insensitive,
     * then relative dir) so the list is stable between refreshes.
     */
    fun scan(treeUri: Uri): ScanResult {
        val resolver = AppContext.instance.contentResolver
        if (!hasPersistedPermission(treeUri)) {
            return ScanResult(
                savedFolderName() ?: "已选文件夹", emptyList(), false,
                "文件夹授权已失效（系统收回了读取权限），请点「更换文件夹」重新选择一次。"
            )
        }
        val files = mutableListOf<BoxFolderFile>()
        var truncated = false
        var scanned = 0
        var folderName = savedFolderName() ?: "已选文件夹"
        try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            // Root display name, best effort.
            val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
            resolver.query(
                rootUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.takeIf { it.isNotBlank() }?.let { folderName = it }
                }
            }
            // Stack of (documentId, relativeDir, depth); iterative so a
            // deep tree cannot blow the call stack.
            val stack = ArrayDeque<Triple<String, String, Int>>()
            stack.addLast(Triple(rootDocId, "", 0))
            while (stack.isNotEmpty()) {
                if (files.size >= MAX_FILES || scanned >= MAX_ENTRIES_SCANNED) {
                    truncated = true
                    break
                }
                val (docId, relDir, depth) = stack.removeLast()
                val childrenUri =
                    DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                resolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_SIZE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED
                    ),
                    null, null, null
                )?.use { cursor ->
                    while (cursor.moveToNext()) {
                        scanned++
                        if (scanned > MAX_ENTRIES_SCANNED) {
                            truncated = true
                            break
                        }
                        val childId = cursor.getString(0) ?: continue
                        val name = cursor.getString(1) ?: continue
                        val mime = cursor.getString(2)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (depth < MAX_DEPTH) {
                                val childRel =
                                    if (relDir.isEmpty()) name else "$relDir/$name"
                                stack.addLast(Triple(childId, childRel, depth + 1))
                            } else {
                                truncated = true
                            }
                        } else if (isBoxFileName(name)) {
                            if (files.size >= MAX_FILES) {
                                truncated = true
                                break
                            }
                            val size = if (cursor.isNull(3)) -1L else cursor.getLong(3)
                            val modified = if (cursor.isNull(4)) 0L else cursor.getLong(4)
                            val docUri = DocumentsContract
                                .buildDocumentUriUsingTree(treeUri, childId)
                            files += BoxFolderFile(
                                displayName = name,
                                uriString = docUri.toString(),
                                sizeBytes = size,
                                modifiedMillis = modified,
                                relativeDir = relDir
                            )
                        }
                    }
                }
            }
        } catch (e: SecurityException) {
            return ScanResult(
                folderName, emptyList(), false,
                "没有读取这个文件夹的权限了，请点「更换文件夹」重新选择一次。"
            )
        } catch (e: Exception) {
            return ScanResult(
                folderName, emptyList(), false,
                "扫描文件夹失败：${e.message}。可以点「刷新列表」重试，或更换文件夹。"
            )
        }
        files.sortWith(
            compareBy<BoxFolderFile> { it.displayName.lowercase() }
                .thenBy { it.relativeDir.lowercase() }
        )
        return ScanResult(folderName, files, truncated, null)
    }

    /** Read one listed file as text. Blocking IO; background thread. */
    fun readText(uriString: String): Pair<String?, String?> {
        val uri = Uri.parse(uriString)
        return try {
            val bytes = AppContext.instance.contentResolver
                .openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(MAX_FILE_BYTES + 1)
                    var total = 0
                    while (total <= MAX_FILE_BYTES) {
                        val read = input.read(buffer, total, buffer.size - total)
                        if (read < 0) break
                        total += read
                    }
                    if (total > MAX_FILE_BYTES) null else buffer.copyOf(total)
                }
            when {
                bytes == null ->
                    null to "文件超过 8MB 或读不了，不像盒子文件，已放弃读取"
                else -> {
                    val text = decodeText(bytes)
                    if (text.isBlank()) null to "文件读出来是空的" else text to null
                }
            }
        } catch (e: SecurityException) {
            null to "没有读取这个文件的权限了，请点「更换文件夹」重新选择一次。"
        } catch (e: Exception) {
            null to "读取文件失败：${e.message}"
        }
    }

    private fun decodeText(bytes: ByteArray): String {
        val utf8 = String(bytes, Charsets.UTF_8)
        // Replacement chars suggest GBK-encoded Chinese content.
        return if (utf8.count { it == '\uFFFD' } > 4) {
            try {
                String(bytes, charset("GBK"))
            } catch (_: Exception) {
                utf8
            }
        } else utf8
    }
}
