package com.example.morgenbriefing.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.morgenbriefing.ui.theme.*
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

val Weiss = Color.White
val KachelHoehe = 190.dp
val EmailFarben = Indigo to IndigoDeep
val TermineFarben = Teal to TealDeep
val VerkehrFarben = Orange to OrangeDeep
val TablettenFarben = Rose to RoseDeep
val EinkaufFarben = Emerald to EmeraldDeep
val TagebuchFarben = Fuchsia to FuchsiaDeep

fun wetterFarben(code: Int?): Pair<Color, Color> = when (code) {
    null, 0, 1 -> Sky to SkyDeep
    2, 3, 45, 48 -> Slate to SlateDeep
    51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> RainBlue to RainDeep
    71, 73, 75, 77, 85, 86 -> Cyan to CyanDeep
    95, 96, 99 -> Violet to VioletDeep
    else -> Sky to SkyDeep
}

fun wetterEmoji(code: Int): String = when (code) {
    0 -> "☀️"
    1 -> "🌤️"
    2 -> "⛅"
    3 -> "☁️"
    45, 48 -> "🌫️"
    51, 53, 55, 56, 57, 80, 81, 82 -> "🌦️"
    61, 63, 65, 66, 67 -> "🌧️"
    71, 73, 75, 77 -> "❄️"
    85, 86 -> "🌨️"
    95, 96, 99 -> "⛈️"
    else -> "🌡️"
}

fun uhrzeit(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))

@Composable
fun KachelRahmen(
    farben: Pair<Color, Color>,
    emoji: String,
    titel: String,
    index: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    inhalt: @Composable ColumnScope.() -> Unit
) {
    var sichtbar by rememberSaveable(titel) { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!sichtbar) {
            delay(index * 70L)
            sichtbar = true
        }
    }
    val a by animateFloatAsState(if (sichtbar) 1f else 0f, tween(380), label = "alpha")
    val v by animateDpAsState(if (sichtbar) 0.dp else 24.dp, tween(380), label = "versatz")
    val interaktion = remember { MutableInteractionSource() }
    val gedrueckt by interaktion.collectIsPressedAsState()
    val s by animateFloatAsState(if (gedrueckt) 0.97f else 1f, tween(120), label = "skala")

    Column(
        modifier
            .graphicsLayer {
                alpha = a
                translationY = v.toPx()
                scaleX = s
                scaleY = s
            }
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(farben.first, farben.second)))
            .clickable(interactionSource = interaktion, indication = null, onClick = onClick)
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(Weiss.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) { Text(emoji, fontSize = 17.sp) }
            Spacer(Modifier.width(10.dp))
            Text(
                titel.uppercase(),
                color = Weiss.copy(alpha = 0.9f),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp
            )
        }
        Spacer(Modifier.height(14.dp))
        inhalt()
    }
}

@Composable
fun Pill(text: String) {
    Box(
        Modifier.clip(RoundedCornerShape(50)).background(Weiss.copy(alpha = 0.2f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) { Text(text, color = Weiss, style = MaterialTheme.typography.labelMedium) }
}

@Composable
fun ColumnScope.PlatzhalterInhalt(haupt: String, unter: String, pill: String) {
    Text(haupt, color = Weiss, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(4.dp))
    Text(unter, color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.weight(1f))
    Pill(pill)
}

@Composable
fun DetailRahmen(
    farben: Pair<Color, Color>,
    onZurueck: () -> Unit,
    kopf: @Composable ColumnScope.() -> Unit,
    inhalt: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(bottomStart = 32.dp, bottomEnd = 32.dp))
                .background(Brush.linearGradient(listOf(farben.first, farben.second)))
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            TextButton(
                onClick = onZurueck,
                colors = ButtonDefaults.textButtonColors(contentColor = Weiss)
            ) { Text("‹ Zurück") }
            Column(Modifier.padding(horizontal = 8.dp, vertical = 8.dp).padding(bottom = 16.dp)) {
                kopf()
            }
        }
        Column(
            Modifier.padding(20.dp).navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) { inhalt() }
    }
}

@Composable
fun KopfText(haupt: String, unter: String) {
    Text(haupt, color = Weiss, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
    Text(unter, color = Weiss.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyLarge)
}

@Composable
fun InfoKarte(titel: String, text: String) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(titel, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun ErrorBanner(message: String, onDismiss: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                message,
                color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) { Text("OK") }
        }
    }
}
