package com.raweditor.app.ui.library

import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.dp
import com.raweditor.app.data.LibraryPhoto

@Composable
fun Modifier.pinchGrid(columns: Int, resize: (Int) -> Unit): Modifier {
    val latest by rememberUpdatedState(columns)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(false, PointerEventPass.Initial)
            var factor=1f
            var count=latest
            var pinching=false
            do {
                val event=awaitPointerEvent(PointerEventPass.Initial)
                if (event.changes.count { it.pressed }>=2) {
                    pinching=true
                    factor*=event.calculateZoom()
                    if (factor>1.20f || factor<.83f) {
                        count=(count+if(factor>1f) -1 else 1).coerceIn(2,6)
                        resize(count)
                        factor=1f
                    }
                }
                if(pinching) event.changes.forEach { it.consume() }
            } while(event.changes.any { it.pressed })
        }
    }
}

@Composable
fun MonthAlbums(photos: List<LibraryPhoto>, close: ()->Unit, select: (String)->Unit) {
    val albums=remember(photos) { photos.groupingBy(::shotMonth).eachCount().entries
        .sortedByDescending { if(it.key=="日期未知") "" else it.key } }
    AlertDialog(onDismissRequest=close,title={Text("按拍摄月份浏览")},text={
        LazyColumn(Modifier.heightIn(max=390.dp)) {
            item { TextButton({ select(GROUP_ALL) }) { Text("全部照片  ·  ${photos.size}") } }
            items(albums) { entry ->
                TextButton({ select(ALBUM_PREFIX+entry.key) },Modifier.fillMaxWidth()) {
                    Text(entry.key,Modifier.weight(1f))
                    Text("${entry.value} 张")
                }
            }
        }
    },confirmButton={ TextButton(close) { Text("关闭") } })
}
