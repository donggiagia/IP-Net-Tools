package com.donggiagia.nettools.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.donggiagia.nettools.core.DeviceType

val Accent = Color(0xFFFF4A1C)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme())
        darkColorScheme(primary = Color(0xFFFF7A55), secondary = Color(0xFFFFB39E), background = Color(0xFF120D0B), surface = Color(0xFF1D1613))
    else lightColorScheme(primary = Color(0xFFC23300), secondary = Accent, background = Color.White, surface = Color(0xFFF6F4F2))
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun Title(text: String, sub: String? = null) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
        Text(text, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun InfoCard(content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp)) { content() }
    }
}

@Composable
fun Tag(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.15f), shape = RoundedCornerShape(50)) {
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

@Composable
fun Line(label: String, value: String?) {
    Row(Modifier.padding(vertical = 2.dp)) {
        Text(label, Modifier.width(110.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        Spacer(Modifier.width(6.dp))
        Text(value ?: "–", fontSize = 14.sp)
    }
}

val Good = Color(0xFF1E9E55)
val Warn = Color(0xFFD08A00)
val Bad = Color(0xFFD6312E)

fun typeColor(t: DeviceType): Color = when (t) {
    DeviceType.CAMERA -> Bad
    DeviceType.UNKNOWN -> Warn
    DeviceType.ROUTER -> Color(0xFF3B6FD8)
    else -> Color(0xFF6B6B6B)
}
