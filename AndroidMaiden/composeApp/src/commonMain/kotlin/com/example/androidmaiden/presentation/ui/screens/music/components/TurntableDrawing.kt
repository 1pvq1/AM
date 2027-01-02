package com.example.androidmaiden.presentation.ui.screens.music.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import com.example.androidmaiden.presentation.ui.theme.core.MusicTokens
import com.example.androidmaiden.presentation.ui.theme.core.VinylPalette as Paint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val spindle = Offset(411f, 382f)
private val pivot = Offset(852f, 190f)
private val metalSweep = Paint.metal + Paint.metal.reversed()

/** The light stays fixed on the grooves as the label turns underneath the pickup. */
internal fun DrawScope.drawPlinth() {
    val bounds = Size(1000f, 1000f / MusicTokens.deckRatio)
    drawRect(Brush.verticalGradient(Paint.wood, endY = bounds.height), size = bounds)
    val grain = Random(33)
    repeat(390) {
        val y = grain.nextFloat() * bounds.height
        val shift = grain.nextFloat() * 26f - 13f
        val streak = Path().apply {
            moveTo(0f, y)
            cubicTo(210f, y + shift, 805f, y - shift, 1000f, y + shift / 2)
        }
        val tone = if (grain.nextBoolean()) Paint.gold else Paint.black
        drawPath(streak, tone.copy(alpha = grain.nextFloat() * .19f), style = Stroke(grain.nextFloat() * 3f + .5f))
    }
    drawRoundRect(Paint.black.copy(.75f), Offset(5f, 5f), Size(990f, bounds.height - 10),
        CornerRadius(26f), style = Stroke(9f))
    drawRoundRect(Paint.gold.copy(.42f), Offset(9f, 9f), Size(982f, bounds.height - 22),
        CornerRadius(22f), style = Stroke(2f))

    drawCircle(Paint.black.copy(.72f), 362f, spindle + Offset(0f, 8f))
    drawCircle(Brush.sweepGradient(metalSweep, spindle), 361f, spindle)
    drawCircle(Paint.black, 350f, spindle)
    for (i in 0 until 200) {
        val angle = 2 * PI * i / 200
        val center = spindle + Offset(cos(angle).toFloat(), sin(angle).toFloat()) * 345f
        drawCircle(if (i % 4 == 0) Paint.paper else Paint.steel, 2.45f, center)
    }
    drawCircle(Paint.rubber, 339f, spindle)
    drawCircle(Brush.sweepGradient(listOf(Paint.black, Paint.black, Paint.darkSteel, Paint.black, Paint.black,
        Paint.rubber, Paint.black, Paint.black, Paint.gloss, Paint.black, Paint.black, Paint.rubber, Paint.black),
        spindle), 334f, spindle)
    for (groove in 0..100) {
        val radius = 329f - 2f * groove
        val band = groove % 20
        if (band == 0) {
            drawCircle(Paint.black.copy(.68f), radius, spindle, style = Stroke(5f))
        } else {
            drawCircle(Paint.steel.copy(if (band == 2) .24f else .11f), radius, spindle, style = Stroke(.85f))
        }
    }
    drawCircle(Paint.black, 126f, spindle)
    drawCircle(Paint.steel.copy(.4f), 119f, spindle, style = Stroke(1.4f))
    drawCircle(Paint.brass, 109f, spindle)

    // The knurled power lamp and the etched scale alongside the vertical volume fader.
    bearing(Offset(77f, 77f), 46f)
    drawRoundRect(Paint.black.copy(.66f), Offset(885f, 400f), Size(89f, 315f), CornerRadius(12f))
    drawRoundRect(Paint.gold.copy(.44f), Offset(885f, 400f), Size(89f, 315f), CornerRadius(12f), style = Stroke(2f))
    for (i in 0..16) {
        val y = 460f + i * 12.5f
        drawLine(Paint.paper.copy(.65f), Offset(893f, y), Offset(if (i % 4 == 0) 910f else 902f, y), 2f)
    }
    drawLine(Paint.paper, Offset(922f, 423f), Offset(938f, 423f), 2.5f)
    drawLine(Paint.paper, Offset(930f, 415f), Offset(930f, 431f), 2.5f)
    drawLine(Paint.paper, Offset(922f, 695f), Offset(938f, 695f), 2.5f)
    for (x in listOf(748f, 931f)) screw(Offset(x, 776f), 11f)
    for (y in listOf(773f, 779f)) drawLine(Paint.brass, Offset(776f, y), Offset(904f, y), 2.5f)
}

private fun DrawScope.bearing(center: Offset, radius: Float) {
    drawCircle(Paint.black.copy(.55f), radius, center + Offset(3f, 7f))
    drawCircle(Brush.sweepGradient(metalSweep, center), radius, center)
    drawCircle(Paint.black, radius * .92f, center)
    drawCircle(Brush.sweepGradient(listOf(Paint.rubber, Paint.darkSteel, Paint.black, Paint.darkSteel, Paint.rubber),
        center), radius * .79f, center)
    drawCircle(Paint.steel, radius * .68f, center, style = Stroke(1.4f))
}

private fun DrawScope.screw(center: Offset, radius: Float) {
    drawCircle(Paint.black, radius + 2f, center)
    drawCircle(Brush.sweepGradient(metalSweep, center), radius, center)
    val slit = Offset(radius * .54f, -radius * .54f)
    drawLine(Paint.base, center - slit, center + slit, 2.7f)
}

internal fun DrawScope.drawSpindleAndPivot(playing: Boolean) {
    drawCircle(Paint.black.copy(.6f), 14f, spindle + Offset(1f, 3f))
    drawCircle(Brush.sweepGradient(metalSweep, spindle), 10f, spindle)
    drawCircle(Paint.paper, 5f, spindle)
    if (playing) {
        val lamp = Offset(77f, 77f)
        drawCircle(Brush.radialGradient(listOf(Paint.light, Color.Transparent), lamp, 33f), 33f, lamp)
        drawCircle(Paint.gold, 11f, lamp)
    } else drawCircle(Paint.brass, 10f, Offset(77f, 77f))
    bearing(pivot, 111f)
    bearing(pivot, 69f)
    screw(Offset(934f, 202f), 14f)
    drawLine(Paint.darkSteel, Offset(885f, 245f), Offset(922f, 325f), 13f, StrokeCap.Round)
    drawLine(Paint.paper, Offset(882f, 245f), Offset(919f, 325f), 3f, StrokeCap.Round)
    drawCircle(Paint.black, 12f, Offset(923f, 325f))
    drawRoundRect(Paint.black, Offset(821f, 353f), Size(63f, 23f), CornerRadius(6f))
    drawLine(Paint.steel, Offset(828f, 358f), Offset(876f, 358f), 2f)
}

/** Curved tube, counterweight, headshell and stylus form one rigid assembly about the pivot. */
internal fun DrawScope.drawTonearm() {
    val tube = Path().apply {
        moveTo(901f, 62f)
        lineTo(pivot.x, pivot.y)
        cubicTo(779f, 367f, 813f, 476f, 674f, 567f)
    }
    translate(9f, 14f) {
        drawPath(tube, Paint.black.copy(.65f), style = Stroke(28f))
        drawLine(Paint.black.copy(.66f), Offset(670f, 574f), Offset(618f, 615f), 52f)
    }
    drawPath(tube, Paint.black, style = Stroke(23f))
    drawPath(tube, Paint.darkSteel, style = Stroke(20f))
    translate(-2f, -2f) { drawPath(tube, Paint.steel, style = Stroke(13f)) }
    translate(-5f, -4f) { drawPath(tube, Paint.paper, style = Stroke(4f)) }
    rotate(21f, pivot) {
        val finish = Brush.horizontalGradient(Paint.metal, startX = 816f, endX = 888f)
        drawRoundRect(Paint.black, Offset(814f, 39f), Size(76f, 84f), CornerRadius(8f))
        drawRoundRect(finish, Offset(816f, 41f), Size(72f, 80f), CornerRadius(6f))
        for (i in 0..8) drawLine(Paint.black.copy(.67f), Offset(817f, 57f + 4f * i), Offset(887f, 57f + 4f * i), 2.5f)
        drawRoundRect(finish, Offset(812f, 164f), Size(80f, 52f), CornerRadius(10f))
        bearing(pivot, 30f)
        screw(pivot, 12f)
    }
    val cartridge = Offset(647f, 590f)
    rotate(-39f, cartridge) {
        drawRoundRect(Brush.verticalGradient(Paint.metal, startY = 574f, endY = 606f),
            Offset(670f, 573f), Size(43f, 34f), CornerRadius(5f))
        drawRoundRect(Paint.label, Offset(585f, 577f), Size(27f, 26f), CornerRadius(3f))
        drawRoundRect(Paint.black, Offset(595f, 563f), Size(97f, 54f), CornerRadius(7f))
        drawRoundRect(Paint.darkSteel, Offset(598f, 566f), Size(90f, 47f), CornerRadius(5f))
        drawLine(Paint.steel, Offset(603f, 568f), Offset(684f, 568f), 2f)
        screw(Offset(613f, 579f), 5f)
        screw(Offset(613f, 601f), 5f)
        for (i in 0..2) drawCircle(Paint.black, 7f, Offset(638f + i * 18f, 590f))
        drawLine(Paint.steel, Offset(643f, 611f), Offset(627f, 646f), 6f, StrokeCap.Round)
    }
}
