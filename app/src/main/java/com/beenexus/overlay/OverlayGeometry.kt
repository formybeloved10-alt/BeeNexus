package com.beenexus.overlay

/** Чистая логика позиционирования панели — покрыта unit-тестом. */
object OverlayGeometry {
    fun clamp(x: Int, y: Int, viewW: Int, viewH: Int, screenW: Int, screenH: Int): Pair<Int, Int> {
        val maxX = (screenW - viewW).coerceAtLeast(0)
        val maxY = (screenH - viewH).coerceAtLeast(0)
        return x.coerceIn(0, maxX) to y.coerceIn(0, maxY)
    }

    /** Прилипание к ближайшему краю экрана после отпускания (для свёрнутого значка). */
    fun snapToEdge(x: Int, viewW: Int, screenW: Int): Int =
        if (x + viewW / 2 < screenW / 2) 0 else (screenW - viewW).coerceAtLeast(0)
}
