package com.raweditor.app.ui.components

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.*
import com.raweditor.app.model.EditParameters
import kotlin.math.*

@Composable
internal fun NumberDialog(label: String, value: Float, range: ClosedFloatingPointRange<Float>,
    scale: Float, kelvin: Boolean, close: () -> Unit, confirm: (Float) -> Unit) {
    fun shown(n: Float) = if (kelvin) EditParameters(temperature=n).temperatureKelvin().roundToInt().toFloat()
        else (n*scale*100).roundToInt()/100f
    fun format(n: Float) = n.toString().removeSuffix(".0")
    val low = min(shown(range.start),shown(range.endInclusive))
    val high = max(shown(range.start),shown(range.endInclusive))
    val initial = format(shown(value))
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(0,initial.length))) }
    val focus = remember { FocusRequester() }
    val number = field.text.trim().replace(',','.').toFloatOrNull()?.takeIf { it in low..high }
    AlertDialog(onDismissRequest = close, title = { Text(label) }, text = {
        OutlinedTextField(field, { field = it }, singleLine = true, modifier = Modifier.focusRequester(focus),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            label = { Text("${format(low)} 至 ${format(high)}" + if (kelvin) " K" else "") },
            isError = number == null, leadingIcon = if (low >= 0f) null else ({
                TextButton(onClick = {
                    val s = if (field.text.startsWith("-")) field.text.drop(1) else "-" + field.text
                    field = TextFieldValue(s, TextRange(s.length))
                }) { Text("±") }
            }))
        LaunchedEffect(Unit) { focus.requestFocus() }
    }, confirmButton = {
        TextButton(enabled = number != null, onClick = {
            if (number != null) {
                val n = if (!kelvin) number / scale else {
                    val diff = (5500f-number) / (if (number <= 5500f) 2200f else 3300f)
                    sign(diff)*(sqrt(.45f*.45f+2.2f*abs(diff))-.45f)/1.1f
                }
                confirm(n.coerceIn(range))
            }
        }) { Text("确定") }
    }, dismissButton = { TextButton(onClick = close) { Text("取消") } })
}
