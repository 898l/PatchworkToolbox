package com.project.lumina.client.util

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import com.project.lumina.relay.diagnostics.ConnectionDiagnostics

class ServerInit {

    companion object {
        fun addMinecraftServer(context: Context, localIp: String) {
            // Timeline marker: this deep link is fired a few seconds
            // after launching MC, possibly while MC is still loading.
            ConnectionDiagnostics.event(
                "发送加服深链", "minecraft://addExternalServer -> $localIp:19132"
            )
            val uri = "minecraft://?addExternalServer=§bLumina Client|${localIp}:19132".toUri()
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }


    }

}