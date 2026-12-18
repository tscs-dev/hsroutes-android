package me.zincbox.tscs.ui.component

import android.annotation.SuppressLint
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import kotlin.math.roundToInt
import androidx.core.graphics.withScale


@Composable
fun AppLauncherIcon(
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(percent = 26),
    shadowElevation: Dp = 6.dp
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val drawable = remember(iconRes) {
        ResourcesCompat.getDrawable(resources, iconRes, context.theme)?.mutate()
    }

    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    val foregroundScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.90f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "icon_fg_scale",
    )

    Surface(
        modifier = modifier,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = shadowElevation,
        border = BorderStroke(
            width = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f),
        ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val d = drawable ?: return@Canvas
            drawIntoCanvas { canvas ->
                val nativeCanvas = canvas.nativeCanvas
                val w = size.width
                val h = size.height

                if (d is AdaptiveIconDrawable) {
                    val left = (-w * 0.25f).roundToInt()
                    val top = (-h * 0.25f).roundToInt()
                    val right = (w * 1.25f).roundToInt()
                    val bottom = (h * 1.25f).roundToInt()

                    d.background?.let { bg ->
                        bg.setBounds(left, top, right, bottom)
                        bg.draw(nativeCanvas)
                    }
                    d.foreground?.let { fg ->
                        fg.setBounds(left, top, right, bottom)
                        nativeCanvas.withScale(foregroundScale, foregroundScale, w / 2f, h / 2f) {
                            fg.draw(this)
                        }
                    }
                } else {
                    d.setBounds(0, 0, w.roundToInt(), h.roundToInt())
                    d.draw(nativeCanvas)
                }
            }
        }
    }
}