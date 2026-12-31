package com.raweditor.app.ui.settings

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.raweditor.app.data.PhotoRenderer
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import java.io.File

@Composable
fun CacheTools() {
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var bytes by remember { mutableLongStateOf(-1L) }
    var busy by remember { mutableStateOf(false) }
    var cleared by remember { mutableStateOf(false) }
    suspend fun measure(clean:Boolean) = withContext(Dispatchers.IO) {
        PhotoRenderer.queue.withLock {
            val root=context.cacheDir
            val files=root.listFiles().orEmpty().filter { (it.name.startsWith("adjusted-") || it.name.matches(Regex("thumb[0-9]+[.]jpg"))) && it.extension=="jpg" } +
                File(root,"thumbs").listFiles().orEmpty().filter { it.extension=="jpg" }
            files.filter { it.isFile && !java.nio.file.Files.isSymbolicLink(it.toPath()) && it.canonicalFile.parentFile==it.parentFile?.canonicalFile }.sumOf {
                if(clean && it.delete()) 0L else it.length()
            }
        }
    }
    LaunchedEffect(Unit) { bytes=measure(false) }
    TextButton(enabled=bytes>0 && !busy,onClick={
        busy=true
        scope.launch {
            try { bytes=measure(true); cleared=true } finally { busy=false }
        }
    }) {
        Text(when {
            busy -> "正在清理缩略图…"
            bytes<0 -> "计算缓存大小…"
            cleared && bytes==0L -> "已清理缩略图缓存"
            else -> "一键清理缩略图缓存 · "+android.text.format.Formatter.formatShortFileSize(context,bytes)
        })
    }
}
