package com.raweditor.app

import android.os.Bundle
import android.content.Intent
import androidx.lifecycle.*
import kotlinx.coroutines.launch
import com.raweditor.app.data.ExportService
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.raweditor.app.ui.RawEditorApp
import com.raweditor.app.ui.theme.RawEditorTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                for(uris in ExportService.shares) {
                    val send=Intent(if(uris.size==1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE)
                    send.type=contentResolver.getType(uris.first()) ?: "image/*"
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    if(uris.size==1) send.putExtra(Intent.EXTRA_STREAM,uris.first())
                    else send.putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris)
                    send.clipData=android.content.ClipData.newUri(contentResolver,"照片",uris.first()).apply {
                        uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) }
                    }
                    runCatching { startActivity(Intent.createChooser(send,"分享导出的照片")) }
                        .onFailure { android.widget.Toast.makeText(this@MainActivity,"未找到可用的分享应用",android.widget.Toast.LENGTH_SHORT).show() }
                }
            }
        }
        setContent {
            RawEditorApp()
        }
    }
}
