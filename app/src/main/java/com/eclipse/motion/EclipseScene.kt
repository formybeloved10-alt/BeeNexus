package com.eclipse.motion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.eclipse.design.EclipseColors
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Время сцены в секундах. Кадры идут только пока экран рисуется (в фоне Choreographer молчит — батарея не тратится).
 * При Reduced Motion время стоит на месте.
 */
@Composable
fun rememberSceneTime(animate: Boolean): State<Float> {
    val time = remember { mutableFloatStateOf(1.6f) }
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        val start = withFrameNanos { it } - (time.floatValue * 1e9f).toLong()
        while (true) {
            withFrameNanos { now -> time.floatValue = (now - start) / 1e9f }
        }
    }
    return time
}

/** Наклон телефона (−1..1 по осям) для параллакса. Датчик слушается только пока экран на виду. */
@Composable
fun rememberTilt(enabled: Boolean): State<Offset> {
    val tilt = remember { mutableStateOf(Offset.Zero) }
    val context = LocalContext.current
    DisposableEffect(enabled) {
        if (!enabled) {
            tilt.value = Offset.Zero
            return@DisposableEffect onDispose { }
        }
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        var fx = 0f
        var fy = 0f
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                // Низкочастотный фильтр — без дрожания.
                fx += ((-e.values[0] / 6f).coerceIn(-1f, 1f) - fx) * 0.08f
                fy += (((e.values[1] - 6f) / 6f).coerceIn(-1f, 1f) - fy) * 0.08f
                if (abs(fx - tilt.value.x) > 0.004f || abs(fy - tilt.value.y) > 0.004f) tilt.value = Offset(fx, fy)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm?.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm?.unregisterListener(listener) }
    }
    return tilt
}

// ---------------------------------------------------------------- фон

private class Ember(val x: Float, val y: Float, val speed: Float, val size: Float, val depth: Float, val phase: Float, val hot: Boolean)

private val EMBERS: List<Ember> = run {
    val rnd = java.util.Random(7)
    List(64) {
        Ember(
            x = rnd.nextFloat(), y = rnd.nextFloat(), speed = 0.015f + rnd.nextFloat() * 0.035f,
            size = 0.6f + rnd.nextFloat() * 1.8f, depth = 0.3f + rnd.nextFloat() * 0.7f,
            phase = rnd.nextFloat() * 6.28f, hot = rnd.nextFloat() < 0.25f
        )
    }
}

/**
 * Динамический фон: дымчатая красная туманность, смещающаяся с параллаксом, и тлеющие частицы.
 */
@Composable
fun EclipseBackdrop(modifier: Modifier, time: State<Float>, tilt: State<Offset>, particles: Boolean) {
    Canvas(modifier) {
        val t = time.value
        val p = tilt.value
        drawRect(EclipseColors.Background)
        val w = size.width
        val h = size.height
        // Туманность: три слоя на разной «глубине» двигаются с разной силой
        nebula(Offset(w * 0.5f + p.x * 18f, h * 0.30f + p.y * 12f), w * 0.85f, 0.20f + 0.03f * sin(t * 0.35f))
        nebula(Offset(w * 0.12f + p.x * 34f, h * 0.68f + p.y * 22f), w * 0.55f, 0.10f)
        nebula(Offset(w * 0.92f + p.x * 28f, h * 0.82f + p.y * 18f), w * 0.5f, 0.08f)
        // Виньетка
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f)), center = Offset(w / 2, h * 0.38f), radius = maxOf(w, h) * 0.85f))
        if (particles) {
            for (e in EMBERS) {
                val y = ((e.y - t * e.speed) % 1f + 1f) % 1f
                val x = e.x + 0.015f * sin(t * 0.6f + e.phase)
                val fade = (sin(y * PI.toFloat())).coerceIn(0f, 1f)
                val px = x * w + p.x * 40f * e.depth
                val py = y * h + p.y * 26f * e.depth
                val color = if (e.hot) EclipseColors.NeonRed else EclipseColors.BloodRed
                val r = e.size * density * e.depth
                drawCircle(color.copy(alpha = 0.16f * fade), radius = r * 3.2f, center = Offset(px, py))
                drawCircle(color.copy(alpha = 0.75f * fade * e.depth), radius = r, center = Offset(px, py))
            }
        }
    }
}

private fun DrawScope.nebula(center: Offset, radius: Float, alpha: Float) {
    drawCircle(
        Brush.radialGradient(
            0f to EclipseColors.BloodRed.copy(alpha = alpha),
            0.45f to EclipseColors.PrimaryRed.copy(alpha = alpha * 0.45f),
            1f to Color.Transparent,
            center = center, radius = radius
        ),
        radius = radius, center = center
    )
}

// ---------------------------------------------------------------- символ затмения

private data class Orbit(val radius: Float, val inclination: Float, val node: Float, val speed: Float, val width: Float, val blade: Boolean)

private val ORBITS = listOf(
    Orbit(1.48f, 72f, -28f, 0.10f, 1.0f, true),
    Orbit(1.30f, 64f, 38f, -0.075f, 0.75f, false),
    Orbit(1.72f, 78f, 8f, 0.05f, 0.55f, false)
)

/**
 * Объёмное затмение: чёрный диск с подсветкой по краю, пульсирующая корона, три металлические орбиты
 * в перспективе (задняя половина орбиты уходит за диск, передняя — перед ним), блики на орбитах.
 * [interactive] — диск можно наклонять пальцем, после отпускания он плавно возвращается.
 */
@Composable
fun EclipseSymbol(
    modifier: Modifier,
    time: State<Float>,
    tilt: State<Offset>,
    interactive: Boolean = true,
    intensity: Float = 1f
) {
    val drag = remember { DragTilt() }
    val scope = rememberCoroutineScope()
    val gestures = if (interactive) Modifier.pointerInput(Unit) {
        detectDragGestures(
            onDragEnd = { scope.launch { drag.release() } },
            onDragCancel = { scope.launch { drag.release() } }
        ) { change, amount ->
            change.consume()
            scope.launch { drag.add(amount.x / size.width, amount.y / size.height) }
        }
    } else Modifier

    Canvas(modifier.then(gestures)) {
        val t = time.value
        val p = tilt.value
        val cx = size.width / 2
        val cy = size.height / 2
        val r = size.minDimension * 0.27f
        val yaw = (p.x * 0.35f + drag.x.value * 1.6f)
        val pitch = (p.y * 0.22f + drag.y.value * 1.2f)
        val center = Offset(cx + p.x * 10f, cy + p.y * 8f)
        val pulse = (0.86f + 0.14f * sin(t * 2f * PI.toFloat() / 4.8f)) * intensity

        // 1) Дальнее свечение
        drawCircle(
            Brush.radialGradient(
                0f to EclipseColors.BloodRed.copy(alpha = 0.32f * pulse),
                0.55f to EclipseColors.PrimaryRed.copy(alpha = 0.10f * pulse),
                1f to Color.Transparent,
                center = center, radius = r * 3.1f
            ),
            radius = r * 3.1f, center = center
        )

        // 2) Задние половины орбит
        val rings = ORBITS.map { o -> projectOrbit(o, t, yaw, pitch, center, r) }
        rings.forEachIndexed { i, ring -> drawRing(ring, ORBITS[i], front = false, t = t) }

        // 3) Корона: мягкое кольцо + лучи
        val outer = r * 1.6f
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent,
                (r * 0.94f / outer) to Color.Transparent,
                (r * 1.0f / outer) to EclipseColors.NeonRed.copy(alpha = 0.95f * pulse),
                (r * 1.07f / outer) to EclipseColors.BloodRed.copy(alpha = 0.55f * pulse),
                (r * 1.25f / outer) to EclipseColors.PrimaryRed.copy(alpha = 0.18f * pulse),
                1f to Color.Transparent,
                center = center, radius = outer
            ),
            radius = outer, center = center
        )
        rotate(t * 3f, pivot = center) {
            for (k in 0 until 12) {
                val a = k * 30f + (k % 3) * 7f
                val len = r * (0.32f + 0.18f * ((k * 37) % 5) / 5f) * (0.8f + 0.2f * sin(t * 0.9f + k))
                rotate(a, pivot = center) {
                    drawLine(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, EclipseColors.NeonRed.copy(alpha = 0.32f * pulse), Color.Transparent),
                            startY = center.y - r - len, endY = center.y - r + 4f
                        ),
                        start = Offset(center.x, center.y - r - len), end = Offset(center.x, center.y - r + 4f),
                        strokeWidth = 1.4f * density, cap = StrokeCap.Round
                    )
                }
            }
        }

        // 4) Диск: чёрная сфера, свет со стороны наклона, красная кромка
        val light = Offset(center.x - r * 0.35f + p.x * r * 0.2f, center.y - r * 0.4f + p.y * r * 0.15f)
        drawCircle(
            Brush.radialGradient(
                0f to Color(0xFF1C1416), 0.55f to Color(0xFF0A0708), 1f to Color(0xFF020202),
                center = light, radius = r * 1.5f
            ),
            radius = r, center = center
        )
        // «Лавовые» прожилки у кромки — нижняя часть диска подсвечена короной
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent, 0.82f to Color.Transparent,
                1f to EclipseColors.BloodRed.copy(alpha = 0.45f * pulse),
                center = center, radius = r
            ),
            radius = r, center = center
        )
        drawCircle(
            Brush.sweepGradient(
                listOf(
                    EclipseColors.NeonRed, EclipseColors.PrimaryRed.copy(alpha = 0.4f), EclipseColors.BloodRed,
                    Color.White.copy(alpha = 0.85f), EclipseColors.NeonRed
                ),
                center = center
            ),
            radius = r, center = center, style = Stroke(width = 1.6f * density),
            alpha = 0.9f
        )

        // 5) Передние половины орбит
        rings.forEachIndexed { i, ring -> drawRing(ring, ORBITS[i], front = true, t = t) }

        // 6) Звезда-блик на верхней кромке (как в логотипе)
        val star = Offset(center.x + r * 0.02f, center.y - r * 1.0f)
        val s = r * (0.55f + 0.1f * sin(t * 1.3f)) * intensity
        drawStar(star, s, 0.9f * pulse)
    }
}

private class DragTilt {
    val x = Animatable(0f)
    val y = Animatable(0f)
    suspend fun add(dx: Float, dy: Float) {
        x.snapTo((x.value + dx).coerceIn(-0.6f, 0.6f))
        y.snapTo((y.value + dy).coerceIn(-0.6f, 0.6f))
    }
    suspend fun release() {
        kotlinx.coroutines.coroutineScope {
            launch { x.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 120f)) }
            launch { y.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 120f)) }
        }
    }
}

/** Точка орбиты на экране и её глубина (z > 0 — за диском). */
private class RingPoint(val pos: Offset, val z: Float)

private const val SEGMENTS = 96

private fun projectOrbit(o: Orbit, t: Float, yaw: Float, pitch: Float, center: Offset, r: Float): List<RingPoint> {
    val inc = Math.toRadians(o.inclination.toDouble()).toFloat() + pitch
    val node = Math.toRadians(o.node.toDouble()).toFloat()
    val spin = t * o.speed
    val cosI = cos(inc); val sinI = sin(inc)
    val cosN = cos(node + yaw * 0.6f); val sinN = sin(node + yaw * 0.6f)
    val cosY = cos(yaw); val sinY = sin(yaw)
    val camera = 4.2f
    return List(SEGMENTS + 1) { k ->
        val a = (k.toFloat() / SEGMENTS) * 2f * PI.toFloat() + spin
        // окружность в плоскости XY
        var x = o.radius * cos(a)
        var y = o.radius * sin(a)
        var z = 0f
        // наклон орбиты вокруг X
        val y1 = y * cosI - z * sinI
        val z1 = y * sinI + z * cosI
        y = y1; z = z1
        // поворот линии узлов вокруг оси взгляда
        val x2 = x * cosN - y * sinN
        val y2 = x * sinN + y * cosN
        x = x2; y = y2
        // поворот всей сцены (параллакс/палец) вокруг Y
        val x3 = x * cosY + z * sinY
        val z3 = -x * sinY + z * cosY
        x = x3; z = z3
        val f = camera / (camera + z)
        RingPoint(Offset(center.x + x * r * f, center.y + y * r * f), z)
    }
}

private fun DrawScope.drawRing(points: List<RingPoint>, o: Orbit, front: Boolean, t: Float) {
    val base = o.width * density
    for (k in 0 until points.size - 1) {
        val a = points[k]
        val b = points[k + 1]
        val z = (a.z + b.z) / 2
        // Передняя половина — та, что ближе к зрителю (z < 0)
        if ((z < 0) != front) continue
        // Скрытая диском часть задней половины не рисуется
        val depthLight = (1f - (z + o.radius) / (2 * o.radius)).coerceIn(0f, 1f)  // 1 — ближе всего
        val metal = lerpColor(EclipseColors.MetalDark, Color.White, 0.25f + 0.75f * depthLight)
        val width = base * (0.6f + 1.4f * depthLight)
        val alpha = if (front) 0.95f else 0.38f + 0.3f * depthLight
        drawLine(EclipseColors.BloodRed.copy(alpha = 0.22f * alpha), a.pos, b.pos, strokeWidth = width * 3.2f, cap = StrokeCap.Round)
        drawLine(metal.copy(alpha = alpha), a.pos, b.pos, strokeWidth = width, cap = StrokeCap.Round)
    }
    if (front && o.blade) {
        // Блик, бегущий по орбите
        val idx = (((t * 0.07f) % 1f) * (points.size - 1)).toInt().coerceIn(0, points.size - 1)
        val p = points[idx]
        if (p.z < 0) drawStar(p.pos, 14f * density, 0.85f)
    }
}

private fun DrawScope.drawStar(c: Offset, s: Float, alpha: Float) {
    if (s <= 0f) return
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f * alpha), EclipseColors.NeonRed.copy(alpha = 0.25f * alpha), Color.Transparent), center = c, radius = s * 0.6f), radius = s * 0.6f, center = c)
    val path = Path().apply {
        val k = s * 0.09f
        moveTo(c.x, c.y - s); lineTo(c.x + k, c.y - k); lineTo(c.x + s * 0.55f, c.y); lineTo(c.x + k, c.y + k)
        lineTo(c.x, c.y + s * 0.8f); lineTo(c.x - k, c.y + k); lineTo(c.x - s * 0.55f, c.y); lineTo(c.x - k, c.y - k); close()
    }
    drawPath(path, Color.White.copy(alpha = 0.9f * alpha))
}

private fun lerpColor(a: Color, b: Color, f: Float) = Color(
    a.red + (b.red - a.red) * f, a.green + (b.green - a.green) * f, a.blue + (b.blue - a.blue) * f, 1f
)
