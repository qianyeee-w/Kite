package io.github.qianyeeew.kite.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.qianyeeew.kite.R
import io.github.qianyeeew.kite.data.net.Base64Url
import io.github.qianyeeew.kite.data.net.Fingerprint

// ---------------------------------------------------------------------------
// 指纹图案（protocol.md 2.3「指纹图案」）：由证书指纹算出 5 行 5 列、左右对称的色块，帮人一眼核对。
// 电脑配对页用同一个算法（packages/core/src/pairing/pattern.js），两边都用 docs/vectors/fingerprint-pattern.json 测试。
// 图案只是辅助：文字指纹照样显示，指纹校验本身不变。
// ---------------------------------------------------------------------------

/** 图案的一格。[shape]：0 圆角方块、1 圆、2 叶形 ↘、3 叶形 ↗（已按镜像换好）；[color] 是 [PatternColors] 的下标。 */
data class PatternCell(
    val shape: Int,
    val color: Int,
)

/** 5 行，每行 5 格。 */
fun fingerprintPattern(fingerprint: Fingerprint): List<List<PatternCell>> {
    val bytes = checkNotNull(Base64Url.decode32(fingerprint.value))
    return List(SIDE) { r ->
        List(SIDE) { c ->
            val k = 3 * r + minOf(c, SIDE - 1 - c)
            val byte = bytes[k / 2].toInt() and 0xFF
            val n = if (k % 2 == 0) byte shr 4 else byte and 0x0F
            var shape = n shr 2
            // 右边两列照左边镜像：两种叶形互换
            if (c > SIDE / 2 && shape >= 2) shape = 5 - shape
            PatternCell(shape, n and 3)
        }
    }
}

/** 墨、鸢黄、风蓝、灰。图案总是画在白底上，不随深浅色变（两边看到的颜色一样）。 */
val PatternColors = listOf(Color(0xFF161B2E), Color(0xFFFFC83D), Color(0xFF2E5BFF), Color(0xFFCDD2DC))

/** 图案的白底：浅色时和白色卡片融在一起，深色时是卡片里的一块白。 */
private val PatternBackground = Color.White

/**
 * 白底上的指纹图案，宽度由 [modifier] 决定，高度和宽度相同。
 * [gap] 是格子之间的间距，[padding] 是图案到白底边缘的距离。
 */
@Composable
fun FingerprintPattern(
    fingerprint: Fingerprint,
    modifier: Modifier = Modifier,
    gap: Dp = 6.dp,
    padding: Dp = 10.dp,
    radius: Dp = 18.dp,
) {
    val cells = remember(fingerprint) { fingerprintPattern(fingerprint) }
    val description = stringResource(R.string.fingerprint_pattern)
    Box(
        modifier
            .clip(RoundedCornerShape(radius))
            .background(PatternBackground)
            .padding(padding)
            .semantics { contentDescription = description },
    ) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
            val g = gap.toPx()
            val s = (size.minDimension - g * (SIDE - 1)) / SIDE
            val path = Path()
            cells.forEachIndexed { r, row ->
                row.forEachIndexed { c, cell ->
                    val left = c * (s + g)
                    val top = r * (s + g)
                    val (tl, tr, br, bl) = corners(cell.shape).map { CornerRadius(it * s) }
                    path.reset()
                    path.addRoundRect(RoundRect(left, top, left + s, top + s, tl, tr, br, bl))
                    drawPath(path, PatternColors[cell.color])
                }
            }
        }
    }
}

/** 四个角（左上、右上、右下、左下）的半径占边长的比例。 */
private fun corners(shape: Int): List<Float> =
    when (shape) {
        0 -> listOf(SMALL, SMALL, SMALL, SMALL)
        1 -> listOf(ROUND, ROUND, ROUND, ROUND)
        2 -> listOf(SMALL, ROUND, SMALL, ROUND)
        else -> listOf(ROUND, SMALL, ROUND, SMALL)
    }

private const val SIDE = 5
private const val SMALL = 0.2f
private const val ROUND = 0.5f
