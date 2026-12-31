package com.raweditor.app.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import com.raweditor.app.ui.components.ChoiceBar
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.raweditor.app.BuildConfig
import com.raweditor.app.data.AppSettings
import com.raweditor.app.data.ExportFormat
import com.raweditor.app.data.ThemeMode
import kotlin.math.roundToInt

/** 设置页：外观 / 导出 / 照片库 / 关于 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    photoCount: Int,
    totalBytes: Long,
    onThemeMode: (ThemeMode) -> Unit,
    onExportFormat: (ExportFormat) -> Unit,
    onExportQuality: (Int) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            SectionTitle("外观")
            SettingsCard {
                Column(Modifier.padding(12.dp)) {
                    ChoiceBar(ThemeMode.entries, settings.themeMode, { it.label }, onSelect = onThemeMode)
                }
            }

            SectionTitle("编辑性能")
            SettingsCard {
                val ctx=androidx.compose.ui.platform.LocalContext.current
                val prefs=remember { ctx.getSharedPreferences("editor_tools",0) }
                val supported=android.os.Build.VERSION.SDK_INT>=33 && androidx.compose.ui.platform.LocalView.current.isHardwareAccelerated
                val gpu=remember { androidx.compose.runtime.mutableStateOf(prefs.getBoolean("gpu",false)) }
                Row(Modifier.padding(14.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("GPU 调色加速",style=MaterialTheme.typography.titleMedium)
                        Text(if(supported) "拖动基础光效和饱和度时加速预览。复杂调整自动回退，松手后精算。"
                             else "需要 Android 13 及以上和硬件加速",style=MaterialTheme.typography.bodySmall)
                    }
                    androidx.compose.material3.Switch(supported && gpu.value,{
                        gpu.value=it
                        prefs.edit().putBoolean("gpu",it).apply()
                    },enabled=supported)
                }
            }
            val storageContext=androidx.compose.ui.platform.LocalContext.current
            val memory=remember {storageContext.getSharedPreferences("editor_tools",0)}
            val qualityMode=remember{androidx.compose.runtime.mutableIntStateOf(memory.getInt("previewEdge",0))}
            SectionTitle("预览画质 · 下次打开照片生效")
            ChoiceBar(listOf(1280,2048,0),qualityMode.intValue,{when(it){1280->"省内存";2048->"均衡";else->"高清"}}){
                qualityMode.intValue=it
                memory.edit().putInt("previewEdge",it).apply()
            }
            Text("省内存限制长边 1280，均衡 2048，高清采用 RAW 半尺寸。仅影响编辑预览。",style=MaterialTheme.typography.bodySmall)
            SectionTitle("默认导出设置")
            SettingsCard {
                Column(Modifier.padding(12.dp)) {
                    ChoiceBar(ExportFormat.entries, settings.exportFormat, { it.name.uppercase() }, onSelect = onExportFormat)
                    Text(settings.exportFormat.label, Modifier.padding(start = 4.dp, top = 10.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (settings.exportFormat == ExportFormat.Jpeg) {
                    var quality by remember(settings.exportQuality) {
                        mutableFloatStateOf(settings.exportQuality.toFloat())
                    }
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(
                            "JPEG 质量：${quality.roundToInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Slider(
                            value = quality,
                            onValueChange = { quality = it },
                            onValueChangeFinished = { onExportQuality(quality.roundToInt()) },
                            valueRange = 60f..100f,
                        )
                    }
                }
            }

            SectionTitle("照片库")
            SettingsCard {
                InfoRow("照片数量", "$photoCount 张")
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                InfoRow("原片大小", formatBytes(totalBytes))
                val usage by androidx.compose.runtime.produceState<List<Long>>(emptyList(),storageContext){
                    value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
                        fun disk(dir:java.io.File)=dir.walkTopDown().filter{it.isFile}.sumOf{it.length()}
                        val lib=java.io.File(storageContext.filesDir,"library")
                        listOf(disk(java.io.File(lib,"photos")),disk(java.io.File(lib,"thumbs")),disk(storageContext.cacheDir),storageContext.filesDir.usableSpace)
                    }
                }
                if(usage.size==4){
                    InfoRow("回收站等原片",formatBytes((usage[0]-totalBytes).coerceAtLeast(0L)))
                    InfoRow("缩略图",formatBytes(usage[1]))
                    InfoRow("缓存目录",formatBytes(usage[2]))
                    InfoRow("设备可用",formatBytes(usage[3]))
                }
            }

            CacheTools()
            SectionTitle("关于")
            SettingsCard {
                InfoRow("版本", "${BuildConfig.VERSION_NAME} · Build ${BuildConfig.VERSION_CODE}")
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                InfoRow("RAW 引擎", "LibRaw 0.22.3")
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                Text(
                    "照片与设置仅保存在本机。RAW 解码与调色全部在设备本地完成，不上传任何数据。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth().animateContentSize(
            animationSpec = tween(200, easing = FastOutSlowInEasing),
        ),
    ) {
        Column(content = content)
    }
}


@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatBytes(b: Long): String = when {
    b >= 1L shl 30 -> "%.2f GB".format(b.toDouble() / (1L shl 30))
    b >= 1L shl 20 -> "%.1f MB".format(b.toDouble() / (1L shl 20))
    else -> "$b B"
}
