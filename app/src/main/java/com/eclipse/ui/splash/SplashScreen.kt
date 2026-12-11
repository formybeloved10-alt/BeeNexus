package com.eclipse.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.eclipse.BuildConfigInfo
import com.eclipse.design.EclipseColors
import com.eclipse.design.LocalMotion
import com.eclipse.design.Wordmark
import com.eclipse.motion.EclipseSymbol
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Заставка: затмение «проявляется» из темноты, затем надпись. */
@Composable
fun SplashScreen(time: State<Float>, tilt: State<Offset>, onDone: () -> Unit) {
    val motion = LocalMotion.current
    val disc = remember { Animatable(if (motion.animate) 0f else 1f) }
    val word = remember { Animatable(if (motion.animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (motion.animate) {
            launch { disc.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
            delay(550)
            word.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
            delay(500)
        } else {
            delay(350)
        }
        onDone()
    }
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        EclipseSymbol(
            Modifier
                .fillMaxWidth(0.92f)
                .aspectRatio(1f)
                .graphicsLayer {
                    alpha = disc.value
                    val s = 0.72f + 0.28f * disc.value
                    scaleX = s; scaleY = s
                    rotationZ = (1f - disc.value) * -18f
                },
            time, tilt, interactive = false, intensity = disc.value
        )
        Column(
            Modifier.graphicsLayer {
                alpha = word.value
                translationY = (1f - word.value) * 18.dp.toPx()
            },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Wordmark()
            Spacer(Modifier.height(6.dp))
            Text("v${BuildConfigInfo.VERSION} · LUAU RUNTIME", style = MaterialTheme.typography.labelSmall, color = EclipseColors.TextSecondary)
        }
    }
}
