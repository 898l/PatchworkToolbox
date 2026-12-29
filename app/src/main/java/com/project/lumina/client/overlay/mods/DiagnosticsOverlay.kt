/*
 * PatchworkToolbox connection-diagnostics UI (added on top of
 * Lumina Client, GPL-3.0-or-later). Independent of the toolbox
 * panel: a small floating "诊断" button opens a panel showing the
 * ConnectionDiagnostics timeline (relay state, MC connection
 * target, protocol negotiation, last packets, stuck stage), the
 * system VPN state, and any resource-pack injection residue, with
 * one-tap copy / stop-relay / clean-own-residue actions. The same
 * content is reachable from the app main screen before launching
 * MC. Cleanup only deletes .mcpack/.mcaddon files this app itself
 * downloaded into its own external files dir — it never touches
 * MC saves or MC's data directory.
 */
package com.project.lumina.client.overlay.mods

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Environment
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.project.lumina.client.overlay.manager.OverlayManager
import com.project.lumina.client.overlay.manager.OverlayWindow
import com.project.lumina.client.service.Services
import com.project.lumina.relay.diagnostics.ConnectionDiagnostics
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Scans for injection residue and system VPN state. Read-only
 *  except [cleanupOwnMcPacks], which only deletes this app's own
 *  downloaded pack files. */
object ResidueScanner {

    private val packExtensions = listOf(".mcpack", ".mcaddon", ".mcworld", ".mctemplate")

    /** Pack files this app downloaded (old InjectNeko/MCPackUtils
     *  wrote to getExternalFilesDir and handed them to MC). */
    fun ownPackFiles(context: Context): List<File> {
        val dir = context.getExternalFilesDir(null) ?: return emptyList()
        return dir.listFiles()
            ?.filter { file -> packExtensions.any { file.name.lowercase().endsWith(it) } }
            ?.sortedBy { it.name }
            ?: emptyList()
    }

    /** Delete only this app's own downloaded pack files. Returns
     *  how many were deleted. MC's imported copies (if any) live in
     *  MC's data and must be removed inside MC — see report text. */
    fun cleanupOwnMcPacks(context: Context): Int {
        var deleted = 0
        ownPackFiles(context).forEach { file ->
            if (runCatching { file.delete() }.getOrDefault(false)) deleted++
        }
        ConnectionDiagnostics.event("清理注入残留", "删除本应用下载的资源包文件 $deleted 个")
        return deleted
    }

    fun vpnState(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "未知(无ConnectivityManager)"
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val vpnActive = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        return if (vpnActive) {
            "系统VPN已开启(本应用无VpnService,应为其他应用的VPN)"
        } else {
            "系统VPN未开启(本应用无VpnService,不劫持流量)"
        }
    }

    private fun describe(file: File): String {
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(file.lastModified()))
        return "${file.name} (${file.length() / 1024}KB, $date)"
    }

    /** Read-only listing of MC's external data dir, if accessible.
     *  Never deletes anything there; worlds are only counted. */
    private fun mcDataReport(): String {
        val base = File(
            Environment.getExternalStorageDirectory(),
            "Android/data/com.mojang.minecraftpe/files/games/com.mojang"
        )
        if (!base.isDirectory) {
            return "MC外部数据目录: 不存在或不可访问 (${base.absolutePath})\n" +
                "  (MC可能使用内部存储;请在MC 设置>存储 里确认,注入包在 设置>全局资源 里移除)"
        }
        val sb = StringBuilder()
        sb.appendLine("MC外部数据目录: ${base.absolutePath}")
        listOf("resource_packs", "behavior_packs", "skin_packs").forEach { name ->
            val dir = File(base, name)
            val entries = if (dir.isDirectory) dir.list()?.sorted() else null
            sb.appendLine(
                "  $name/: " + when {
                    entries == null -> "不存在/不可读"
                    entries.isEmpty() -> "(空)"
                    else -> entries.joinToString(", ")
                }
            )
        }
        val globalPacks = File(base, "global_resource_packs.json")
        sb.appendLine("  global_resource_packs.json: ${if (globalPacks.isFile) "存在(${globalPacks.length()}B)" else "不存在"}")
        val worlds = File(base, "minecraftWorlds")
        sb.appendLine("  minecraftWorlds/: ${if (worlds.isDirectory) "${worlds.list()?.size ?: 0} 个条目(存档,勿删)" else "不存在/不可读"}")
        return sb.toString().trimEnd()
    }

    fun report(context: Context): String {
        val own = ownPackFiles(context)
        val sb = StringBuilder()
        sb.appendLine("--- VPN / 注入残留 ---")
        sb.appendLine("VPN: ${vpnState(context)}")
        sb.appendLine(
            "中继服务: ${if (Services.isActive) "运行中(占用UDP 19132)" else "未运行"}" +
                " 目标=${Services.currentServerHostName.ifEmpty { "-" }}"
        )
        sb.appendLine(
            "本应用下载的资源包文件: " +
                if (own.isEmpty()) "无" else own.joinToString("; ") { describe(it) }
        )
        sb.appendLine(mcDataReport())
        sb.appendLine(
            "说明: 旧版注入是把.mcpack发给MC导入;若已导入并启用," +
                "需在MC 设置>全局资源 中停用/删除该包,本应用不会改MC数据目录。"
        )
        return sb.toString()
    }
}

@Composable
fun DiagnosticsContent(onClose: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var revision by remember { mutableLongStateOf(ConnectionDiagnostics.revision) }
    var refreshTick by remember { mutableLongStateOf(0L) }
    var status by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        while (true) {
            delay(700)
            val current = ConnectionDiagnostics.revision
            if (current != revision) revision = current
        }
    }

    val text = remember(revision, refreshTick) {
        ConnectionDiagnostics.snapshotText() + "\n" + ResidueScanner.report(context)
    }

    Column(modifier = Modifier.padding(14.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                "连接诊断",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(onClick = onClose) { Text("关闭") }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                clipboard.setText(AnnotatedString(text))
                status = "诊断文本已复制,可粘贴发给开发者"
                Toast.makeText(context, "诊断文本已复制", Toast.LENGTH_SHORT).show()
            }) { Text("复制诊断文本") }
            OutlinedButton(onClick = { refreshTick++ }) { Text("刷新") }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                Services.forceStop(context)
                status = "已请求停止中继(释放UDP 19132并隐藏悬浮窗)"
                refreshTick++
            }) { Text("一键停止中继") }
            OutlinedButton(onClick = {
                val deleted = ResidueScanner.cleanupOwnMcPacks(context)
                status = if (deleted > 0) {
                    "已删除本应用下载的资源包文件 $deleted 个;若MC已导入该包,还需在MC 设置>全局资源 中移除"
                } else {
                    "本应用目录无资源包残留;若MC已导入注入包,请在MC 设置>全局资源 中移除"
                }
                refreshTick++
            }) { Text("清理注入残留") }
        }
        if (status.isNotEmpty()) {
            Text(status, color = Color(0xFF9CCC65), fontSize = 13.sp,
                modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .background(Color(0xFF141419), RoundedCornerShape(8.dp))
                .padding(10.dp)
        ) {
            SelectionContainer {
                Text(
                    text = text,
                    color = Color(0xFFE0E0E0),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            }
        }
    }
}

/** Small draggable floating button that opens the diagnostics panel. */
class DiagnosticsFloatingButton : OverlayWindow() {

    private val _layoutParams by lazy {
        super.layoutParams.apply {
            x = 16
            y = 320
        }
    }

    override val layoutParams: WindowManager.LayoutParams
        get() = _layoutParams

    private var panel: DiagnosticsPanelOverlay? = null

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val width = context.resources.displayMetrics.widthPixels
        val height = context.resources.displayMetrics.heightPixels
        Card(
            onClick = {
                if (panel == null) {
                    val overlay = DiagnosticsPanelOverlay { panel = null }
                    panel = overlay
                    OverlayManager.showOverlayWindow(overlay)
                }
            },
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xCC263238)),
            modifier = Modifier
                .padding(4.dp)
                .pointerInput(Unit) {
                    detectDragGestures { _, dragAmount ->
                        _layoutParams.x =
                            (_layoutParams.x + dragAmount.x.toInt()).coerceIn(0, width - 120)
                        _layoutParams.y =
                            (_layoutParams.y + dragAmount.y.toInt()).coerceIn(0, height - 80)
                        windowManager.updateViewLayout(composeView, _layoutParams)
                    }
                }
        ) {
            Text(
                text = "诊断",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}

class DiagnosticsPanelOverlay(
    private val onDismiss: () -> Unit
) : OverlayWindow() {

    private val _layoutParams by lazy {
        super.layoutParams.apply {
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = WindowManager.LayoutParams.MATCH_PARENT
            gravity = Gravity.CENTER
            // Focusable so buttons/selection work; only shown on demand.
            flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
        }
    }

    override val layoutParams: WindowManager.LayoutParams
        get() = _layoutParams

    private fun dismiss() {
        OverlayManager.dismissOverlayWindow(this)
        onDismiss()
    }

    @Composable
    override fun Content() {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x66000000))
                .clickable { dismiss() },
            contentAlignment = Alignment.Center
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xF21E1E24)),
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .heightIn(max = 680.dp)
                    .clickable(enabled = false) {}
            ) {
                DiagnosticsContent(onClose = { dismiss() })
            }
        }
    }
}

/** In-app entry (main screen) so diagnostics are reachable before
 *  the relay/overlay is started. */
@Composable
fun DiagnosticsDialogEntry(modifier: Modifier = Modifier) {
    var show by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { show = true }, modifier = modifier) {
        Text("连接诊断")
    }
    if (show) {
        Dialog(onDismissRequest = { show = false }) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xF21E1E24)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 680.dp)
            ) {
                DiagnosticsContent(onClose = { show = false })
            }
        }
    }
}
