package com.beenexus.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beenexus.design.NexusColors

/** Большая кнопка СТОП, видна всё время, пока работает макрос. */
@Composable
fun StopButton(onStop: () -> Unit) {
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))
            .background(NexusColors.Danger.copy(alpha = 0.92f))
            .border(2.dp, Color.White.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
            .pointerInput(Unit) { detectTapGestures(onPress = { onStop() }) },
        contentAlignment = Alignment.Center
    ) {
        Text("■ СТОП", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
    }
}
