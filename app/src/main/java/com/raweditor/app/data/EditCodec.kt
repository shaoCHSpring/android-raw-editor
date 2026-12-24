package com.raweditor.app.data

import com.raweditor.app.model.*

/** 版本化本地记录。Float.toString 不依赖系统语言，保留往返精度。 */
object EditCodec {
    fun encode(p: EditParameters): String = with(p) {
        buildList {
            add("v1")
            listOf(exposure, contrast, highlights, shadows, whites, blacks,
                temperature, tint, vibrance, saturation).forEach { add(it.toString()) }
            add(highlightRecovery.toString())
            add(crop.quarterTurns.toString())
            add(crop.flipH.toString())
            add(crop.flipV.toString())
            add(crop.aspect.name)
            add((crop.rect != null).toString())
            crop.rect?.let {
                add(it.left.toString()); add(it.top.toString())
                add(it.right.toString()); add(it.bottom.toString())
            }
            curvePoints.forEach { add(it.x.toString()); add(it.y.toString()) }
        }.joinToString("|")
    }

    fun decode(record: String?): EditParameters {
        if (record == null) return EditParameters()
        return runCatching {
            val fields = record.split('|').iterator()
            fun number(range: ClosedFloatingPointRange<Float> = -1f..1f) =
                fields.next().toFloat().also { require(it in range) }
            fun coordinate() = number(0f..1f)
            require(fields.next() == "v1")
            val light = FloatArray(10) { number(if (it == 0) -4f..4f else -1f..1f) }
            val recovery = fields.next().toInt().also { require(it in 0..9) }
            val turns = fields.next().toInt().also { require(it in 0..3) }
            val h = fields.next().toBooleanStrict()
            val v = fields.next().toBooleanStrict()
            val aspect = CropAspect.valueOf(fields.next())
            val rect = if (fields.next().toBooleanStrict()) {
                CropRect(coordinate(), coordinate(), coordinate(), coordinate()).also {
                    require(it.width > 0 && it.height > 0)
                }
            } else null
            val points = buildList {
                while (fields.hasNext()) add(CurvePoint(coordinate(), coordinate()))
            }
            require(points.size >= 2 && points.first().x == 0f && points.last().x == 1f)
            EditParameters(light[0], light[1], light[2], light[3], light[4], light[5],
                light[6], light[7], light[8], light[9], recovery, points,
                CropState(turns, h, v, rect, aspect))
        }.getOrDefault(EditParameters())
    }
}
