package com.example.androidmaiden.presentation.ui.features.character

import androidmaiden.composeapp.generated.resources.Res
import androidmaiden.composeapp.generated.resources.expression_preview_curiosity
import androidmaiden.composeapp.generated.resources.expression_preview_gentle_smile
import androidmaiden.composeapp.generated.resources.expression_preview_pout
import androidmaiden.composeapp.generated.resources.expression_preview_sleepy
import androidmaiden.composeapp.generated.resources.expression_preview_sparkle
import androidmaiden.composeapp.generated.resources.expression_preview_surprise
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.decodeToImageBitmap

internal const val ExpressionPreviewDirectory = "files/expressions-v001"

internal enum class PreviewExpression(val filename: String, val label: StringResource) {
    GENTLE_SMILE("gentle-smile.png", Res.string.expression_preview_gentle_smile),
    CURIOSITY("curiosity.png", Res.string.expression_preview_curiosity),
    SLEEPY("sleepy.png", Res.string.expression_preview_sleepy),
    POUT("pout.png", Res.string.expression_preview_pout),
    SPARKLE("sparkle.png", Res.string.expression_preview_sparkle),
    SURPRISE("surprise.png", Res.string.expression_preview_surprise)
}

internal data class ExpressionPreviewLayers(val skin: Painter, val features: Painter)

@Composable
internal fun rememberExpressionPreview(expression: PreviewExpression?): Result<ExpressionPreviewLayers>? {
    if (expression == null) return null
    return key(expression) {
        produceState<Result<ExpressionPreviewLayers>?>(null) {
            value = try {
                Result.success(loadExpressionPreview(expression))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }.value
    }
}

@OptIn(ExperimentalResourceApi::class)
internal suspend fun loadExpressionPreview(expression: PreviewExpression): ExpressionPreviewLayers =
    withContext(Dispatchers.Default) {
        suspend fun painter(filename: String): Painter {
            val bitmap = Res.readBytes("$ExpressionPreviewDirectory/$filename").decodeToImageBitmap()
            check(bitmap.width == RigWidth && bitmap.height == RigHeight) {
                "Expression preview layer $filename has the wrong canvas size"
            }
            return BitmapPainter(bitmap, filterQuality = FilterQuality.Medium)
        }
        ExpressionPreviewLayers(painter("skin.png"), painter(expression.filename))
    }
