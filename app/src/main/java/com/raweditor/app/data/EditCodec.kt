package com.raweditor.app.data

import com.raweditor.app.model.*

/** 版本化本地记录。Float.toString 不依赖系统语言，保留往返精度。 */
object EditCodec {
    fun encode(p: EditParameters): String = with(p) {
        buildList {
            val extended = finish.effects || finish.grainSize != .35f
            val lens = finish.calibrated || crop.distortion!=0f || masks.any { it.name.isNotEmpty() || it.opacity!=1f }
            val geometry = lens || crop.warped || masks.any { it.combine != Combine.Independent }
            add(if(finish.calibrated) "v9" else if (lens) "v8" else if (geometry) "v7" else if (extended) "v6" else if (finish != Finish()) "v5" else if (masks.isNotEmpty()) "v4" else if (hsl == EditParameters.neutralHsl) "v2" else "v3")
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
            add(clarity.toString()); add(dehaze.toString())
            if (geometry || finish != Finish() || masks.isNotEmpty() || hsl != EditParameters.neutralHsl) hsl.forEach {
                add(it.hue.toString()); add(it.saturation.toString()); add(it.lightness.toString())
            }
            if (geometry || finish != Finish() || masks.isNotEmpty()) {
                add(masks.size.toString())
                masks.forEach { add(MaskCodec.encode(it)) }
            }
            if (geometry || finish != Finish()) {
                listOf(finish.sharp, finish.luma, finish.chroma).forEach { add(it.toString()) }
                finish.wheels.forEach { add(it.hue.toString()); add(it.amount.toString()); add(it.light.toString()) }
            }
            if (geometry || extended) {
                add(finish.vignette.toString()); add(finish.grain.toString()); add(finish.grainSize.toString())
            }
            if (geometry) listOf(crop.angle,crop.horizontal,crop.vertical).forEach { add(it.toString()) }
            if(lens) add(crop.distortion.toString())
            if(finish.calibrated)finish.optics.forEach{add(it.toString())}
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
            val version = fields.next()
            require(version in setOf("v1", "v2", "v3", "v4", "v5", "v6", "v7", "v8","v9"))
            val schema = version.last().digitToInt()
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
            val clarity = if (version != "v1") number() else 0f
            val dehaze = if (version != "v1") number() else 0f
            val hsl = if (schema >= 3) HueRange.entries.map {
                HslBand(number(), number(), number())
            } else EditParameters.neutralHsl
            val masks = if (schema >= 4) {
                val count = fields.next().toInt().also { require(it in 0..LocalMask.LIMIT) }
                List(count) { MaskCodec.decode(fields.next()) }
            } else emptyList()
            val base = if (schema >= 5) Finish(coordinate(),coordinate(),coordinate(),
                List(3) { Wheel(coordinate(), coordinate(), number()) }) else Finish()
            var finish = if (schema >= 6) base.copy(vignette=number(), grain=coordinate(), grainSize=coordinate()) else base
            val crop = CropState(turns,h,v,rect,aspect)
            val oriented = if (schema>=7) crop.copy(angle=number(-45f..45f),horizontal=number(),vertical=number(),distortion=if(schema>=8) number() else 0f) else crop
            if(schema==9)finish=finish.copy(optics=List(10){if(it<6)number() else coordinate()})
            val points = buildList {
                while (fields.hasNext()) add(CurvePoint(coordinate(), coordinate()))
            }
            require(points.size >= 2 && points.first().x == 0f && points.last().x == 1f)
            EditParameters(light[0], light[1], light[2], light[3], light[4], light[5],
                light[6], light[7], light[8], light[9], recovery, points,
                oriented, clarity, dehaze, hsl, masks, finish)
        }.getOrDefault(EditParameters())
    }
}
