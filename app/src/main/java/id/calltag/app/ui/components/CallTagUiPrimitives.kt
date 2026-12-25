package id.calltag.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.calltag.app.ui.theme.CallTagDesign
import id.calltag.app.ui.theme.CallTagRadius
import id.calltag.app.ui.theme.CallTagSpacing
import id.calltag.app.ui.theme.CallTagTouch
import id.calltag.app.ui.theme.CallTagType

/** Warna permukaan Hero Teal yang selalu kontras tinggi terhadap teks putih (light & dark mode). */
@Composable
fun callTagHeroTeal(): Color {
    val colors = CallTagDesign.colors
    return if (colors.isDark) Color(0xFF0E4A45) else colors.brandSolid
}

/** Wadah ikon tonal bulat/kotak-bulat yang menjadi penjangkar visual tiap menu & kartu. */
@Composable
fun TonalIconBox(
    icon: ImageVector,
    tint: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    radius: Dp = CallTagRadius.iconBox,
    contentDescription: String? = null
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(radius))
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/** Pil status ringkas dengan titik warna atau ikon opsional. */
@Composable
fun StatusPill(
    text: String,
    fg: Color,
    bg: Color,
    modifier: Modifier = Modifier,
    showDot: Boolean = false,
    icon: ImageVector? = null
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(CallTagRadius.pill),
        color = bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = CallTagSpacing.xs, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(12.dp)
                )
            } else if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(fg)
                )
            }
            Text(
                text = text,
                color = fg,
                fontSize = CallTagType.caption,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Permukaan kartu Hero modern dengan aksen lingkaran garis tipis subtil (tanpa gradien neon/bayangan kabur).
 */
@Composable
fun HeroBannerSurface(
    containerColor: Color,
    modifier: Modifier = Modifier,
    radius: Dp = CallTagRadius.xl,
    padding: Dp = CallTagSpacing.lg,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(radius),
        color = containerColor
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val stroke = Stroke(width = 1.5.dp.toPx())
                val accent = Color.Black.copy(alpha = 0.14f)
                drawCircle(
                    color = accent,
                    radius = size.minDimension * 0.58f,
                    center = Offset(size.width * 0.92f, size.height * 0.18f),
                    style = stroke
                )
                drawCircle(
                    color = accent,
                    radius = size.minDimension * 0.34f,
                    center = Offset(size.width * 0.98f, size.height * 0.12f),
                    style = stroke
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(padding),
                verticalArrangement = Arrangement.spacedBy(CallTagSpacing.sm),
                content = content
            )
        }
    }
}

/** Tile grid aksi cepat 2×2 berikon tonal. */
@Composable
fun QuickActionTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = CallTagDesign.colors.brandPrimary,
    iconContainer: Color = CallTagDesign.colors.brandContainer
) {
    val colors = CallTagDesign.colors
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = CallTagTouch.action),
        shape = RoundedCornerShape(CallTagRadius.md),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.borderSubtle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = CallTagSpacing.sm, vertical = CallTagSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CallTagSpacing.xs)
        ) {
            TonalIconBox(
                icon = icon,
                tint = iconTint,
                containerColor = iconContainer,
                size = 34.dp,
                iconSize = 17.dp,
                radius = CallTagRadius.sm
            )
            Text(
                text = label,
                color = colors.textPrimary,
                fontSize = CallTagType.label,
                fontWeight = FontWeight.Bold,
                lineHeight = 16.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Header kategori menu huruf kapital kecil (mis. PERLINDUNGAN & DATA). */
@Composable
fun SettingsGroupHeader(
    title: String,
    modifier: Modifier = Modifier
) {
    val colors = CallTagDesign.colors
    Text(
        text = title.uppercase(),
        modifier = modifier.padding(start = CallTagSpacing.xxs, top = CallTagSpacing.xs),
        color = colors.textSecondary,
        fontSize = CallTagType.caption,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp
    )
}
