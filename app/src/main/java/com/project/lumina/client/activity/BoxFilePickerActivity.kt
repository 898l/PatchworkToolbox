/*
 * PatchworkToolbox — SAF trampoline for importing shulker-box files
 * (added on top of Lumina Client, GPL-3.0-or-later; UNTESTED on
 * device).
 *
 * The Toolbox panel is a WindowManager overlay, which cannot host an
 * ActivityResult launcher and would draw above the system picker.
 * The panel therefore hides itself and starts this transparent
 * activity, which immediately opens either ACTION_OPEN_DOCUMENT_TREE
 * (pick the box folder once; persistable read permission is taken
 * and the panel then lists its .txt/.lua files itself) or, as a
 * fallback, ACTION_OPEN_DOCUMENT for a single file. File content is
 * only parsed as data by BoxFileParser; Lua code is never executed.
 */
package com.project.lumina.client.activity

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast

class BoxFilePickerActivity : Activity() {

    companion object {
        private const val REQUEST_PICK = 4711
        private const val REQUEST_TREE = 4712
        private const val MAX_BYTES = 8 * 1024 * 1024

        const val EXTRA_MODE = "patchwork_box_picker_mode"
        const val MODE_FILE = "file"
        const val MODE_TREE = "tree"

        /** Set by NbtToolboxElement before launching; cleared on delivery. */
        @Volatile
        var pendingCallback: ((fileName: String?, content: String?, error: String?) -> Unit)? =
            null

        /** Folder mode: (treeUriString, folderName, error). */
        @Volatile
        var pendingTreeCallback: ((treeUri: String?, folderName: String?, error: String?) -> Unit)? =
            null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getStringExtra(EXTRA_MODE) == MODE_TREE) {
            openTreePicker()
            return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            // Box files are .txt/.lua but often have odd/no extensions
            // or Chinese names, so accept any file and parse by content.
            type = "*/*"
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("text/plain", "text/x-lua", "application/octet-stream", "*/*")
            )
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_PICK)
        } catch (e: Exception) {
            deliver(null, null, "打不开系统文件选择器：${e.message}")
        }
    }

    private fun openTreePicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
            )
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_TREE)
        } catch (e: Exception) {
            deliverTree(null, null, "打不开系统文件夹选择器：${e.message}")
        }
    }

    private fun onTreeResult(resultCode: Int, data: Intent?) {
        val uri: Uri? = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            deliverTree(null, null, "已取消选择文件夹")
            return
        }
        try {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (e: Exception) {
            deliverTree(
                null, null,
                "这个文件夹拿不到长期读取授权（${e.message}），换个文件夹试试，" +
                    "或用下方「单个文件导入」。"
            )
            return
        }
        Thread {
            var name: String? = null
            try {
                val docId = android.provider.DocumentsContract.getTreeDocumentId(uri)
                val docUri = android.provider.DocumentsContract
                    .buildDocumentUriUsingTree(uri, docId)
                contentResolver.query(
                    docUri,
                    arrayOf(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                    null, null, null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) name = cursor.getString(0)
                }
            } catch (_: Exception) {
            }
            runOnUiThread { deliverTree(uri.toString(), name, null) }
        }.start()
    }

    private fun deliverTree(treeUri: String?, folderName: String?, error: String?) {
        val callback = pendingTreeCallback
        pendingTreeCallback = null
        if (callback == null) {
            Toast.makeText(this, error ?: "文件夹已选择，但工具箱面板不在", Toast.LENGTH_LONG)
                .show()
        } else {
            callback(treeUri, folderName, error)
        }
        finish()
    }

    @Deprecated("Trampoline activity; result handled here directly")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_TREE) {
            onTreeResult(resultCode, data)
            return
        }
        if (requestCode != REQUEST_PICK) return
        val uri: Uri? = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            deliver(null, null, "已取消选择文件")
            return
        }
        // Best-effort persistable permission (content is cached locally
        // by BoxFileStore anyway, so failure here is harmless).
        try {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }
        Thread {
            var name: String? = null
            var content: String? = null
            var error: String? = null
            try {
                contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) name = cursor.getString(idx)
                    }
                }
                val bytes = contentResolver.openInputStream(uri)?.use { input ->
                    val buffer = ByteArray(MAX_BYTES + 1)
                    var total = 0
                    while (total <= MAX_BYTES) {
                        val read = input.read(buffer, total, buffer.size - total)
                        if (read < 0) break
                        total += read
                    }
                    if (total > MAX_BYTES) {
                        error = "文件超过 8MB，不像盒子文件，已放弃读取"
                        null
                    } else buffer.copyOf(total)
                } ?: run {
                    error = "读不了这个文件（系统没给读取权限或文件已移动）"
                    null
                }
                if (bytes != null) {
                    // Box files are UTF-8 in practice; GBK fallback for
                    // older Chinese-named files with GBK content.
                    content = decodeText(bytes)
                    if (content.isNullOrBlank()) {
                        error = "文件读出来是空的"
                        content = null
                    }
                }
            } catch (e: Exception) {
                error = "读取文件失败：${e.message}"
            }
            runOnUiThread { deliver(name ?: "盒子文件", content, error) }
        }.start()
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

    private fun deliver(fileName: String?, content: String?, error: String?) {
        val callback = pendingCallback
        pendingCallback = null
        if (callback == null) {
            Toast.makeText(this, error ?: "盒子文件已读取，但工具箱面板不在", Toast.LENGTH_LONG)
                .show()
        } else {
            callback(fileName, content, error)
        }
        finish()
    }
}
