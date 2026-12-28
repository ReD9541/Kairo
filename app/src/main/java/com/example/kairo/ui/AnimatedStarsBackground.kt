package com.example.kairo.ui

import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.kairo.ui.theme.DarkBackgroundEnd
import com.example.kairo.ui.theme.DarkBackgroundStart
import kotlin.random.Random

@Composable
fun AnimatedStarsBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // We will generate the stars once. We need random coordinates between 0 and 1 (relative to screen size)
    val random = remember { Random(42) }
    
    // Layer 1: Small stars, fast (50s)
    val layer1Stars = remember { List(400) { Offset(random.nextFloat(), random.nextFloat()) } }
    // Layer 2: Medium stars, medium speed (100s)
    val layer2Stars = remember { List(150) { Offset(random.nextFloat(), random.nextFloat()) } }
    // Layer 3: Large stars, slow (150s)
    val layer3Stars = remember { List(50) { Offset(random.nextFloat(), random.nextFloat()) } }

    val infiniteTransition = rememberInfiniteTransition(label = "stars")

    val offset1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(50000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "offset1"
    )

    val offset2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(100000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "offset2"
    )

    val offset3 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(150000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "offset3"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(DarkBackgroundEnd, DarkBackgroundStart),
                    radius = 2000f,
                    center = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY) // Fakes "ellipse at bottom"
                )
            )
    ) {
        // One batched drawPoints call per layer, into arrays reused every frame: 3 draw calls and no
        // per-frame allocations, instead of 600 separate drawCircle calls.
        val buffers = remember { listOf(FloatArray(layer1Stars.size * 2), FloatArray(layer2Stars.size * 2), FloatArray(layer3Stars.size * 2)) }
        val paint = remember {
            android.graphics.Paint().apply {
                isAntiAlias = true
                strokeCap = android.graphics.Paint.Cap.ROUND
            }
        }
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height

            // Stars drift up and wrap to the bottom; progress 0 -> 1 is one full screen height.
            fun drawStarLayer(stars: List<Offset>, buffer: FloatArray, radius: Float, progress: Float) {
                stars.forEachIndexed { i, star ->
                    var y = star.y - progress
                    if (y < 0f) y += 1f
                    buffer[i * 2] = star.x * width
                    buffer[i * 2 + 1] = y * height
                }
                paint.strokeWidth = radius * 2
                drawIntoCanvas { it.nativeCanvas.drawPoints(buffer, paint) }
            }

            val star = com.example.kairo.ui.theme.Palettes.now.star ?: return@Canvas   // Contract has none in daylight
            paint.color = star.toArgb()
            drawStarLayer(layer1Stars, buffers[0], 1f, offset1)
            drawStarLayer(layer2Stars, buffers[1], 1.5f, offset2)
            drawStarLayer(layer3Stars, buffers[2], 2.5f, offset3)
        }

        content()
    }
}
