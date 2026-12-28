package com.example.kairo.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.kairo.R

// Orbit building blocks. Every screen uses these, so cards, rows and buttons match the Home ring.
// Everything is round: 24 dp cards, pill rows, circular buttons.

val KairoCardShape = RoundedCornerShape(24.dp)
val KairoPillShape = RoundedCornerShape(percent = 50)
val KairoHairline: Color get() = OrbitTrack

/** Opaque surface for dialogs and sheets: they float over other content, so they can't be see-through. */
val KairoSheetColor: Color get() = OrbitPanel

/**
 * The one surface treatment: a solid panel that hides the stars behind it.
 * [outline] rings it in a colour (what's happening now); [filled] false leaves only a track-coloured
 * outline, which is how Kairo's suggestions look until you keep them.
 */
fun Modifier.kairoPanel(shape: Shape, outline: Color? = null, filled: Boolean = true): Modifier =
    clip(shape)
        .background(if (filled) OrbitPanel else Color.Transparent)
        .then(
            when {
                outline != null -> Modifier.border(BorderStroke(1.5.dp, outline), shape)
                !filled -> Modifier.border(BorderStroke(1.dp, OrbitTrack), shape)
                else -> Modifier
            }
        )

@Composable
fun KairoCard(
    modifier: Modifier = Modifier,
    containerColor: Color = OrbitPanel,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier,
        shape = KairoCardShape,
        colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = OrbitStarlight),
        content = content
    )
}

/** Section heading: Space Grotesk, sentence case, like "Today" on Home. */
@Composable
fun KairoSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.semantics { heading() },
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        color = OrbitStarlight
    )
}

/** Small spaced caps above a value: "LEAVE IN", "UP NEXT". */
@Composable
fun KairoEyebrow(text: String, modifier: Modifier = Modifier, color: Color = OrbitMuted) {
    Text(text.uppercase(), modifier = modifier, style = MaterialTheme.typography.labelSmall, color = color)
}

/** 44 dp circular icon button: the Orbit way to show an action without words. */
@Composable
fun KairoRoundButton(
    icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    container: Color = OrbitPanel,
    tint: Color = OrbitStarlight
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(container)
            .clickable(onClickLabel = contentDescription, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/** Sydney's own mode colours, so trip legs read the way they do on station signs. */
fun transitModeColor(type: String): Color = when (type) {
    "Train" -> Color(0xFFF6891F)
    "Metro" -> Color(0xFF168388)
    "Light Rail" -> Color(0xFFE4022D)
    "Bus", "Coach", "School Bus" -> Color(0xFF00B5EF)
    "Ferry" -> Color(0xFF5AB031)
    "Walk" -> KairoRest
    "Car" -> KairoCommute
    else -> KairoCommute
}

/** The header every page opens with: the Orbit mark, a small date line and one big Space Grotesk title. */
@Composable
fun KairoPageHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Image(painter = painterResource(R.drawable.ic_kairo_mark), contentDescription = null, modifier = Modifier.size(36.dp))
        Column {
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = OrbitMuted)
            }
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                fontFamily = DisplayFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                lineHeight = 32.sp,
                letterSpacing = (-0.3).sp,
                color = OrbitStarlight
            )
        }
    }
}

/** Empty lists get the mark and a next step instead of a bare line of text. */
@Composable
fun KairoEmptyState(title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Image(painter = painterResource(R.drawable.ic_kairo_mark), contentDescription = null, modifier = Modifier.size(64.dp))
        KairoSectionTitle(title)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = OrbitMuted, textAlign = TextAlign.Center)
    }
}

/** Springy press feedback: things you tap give a little, then bounce back. */
@Composable
fun Modifier.kairoPress(interactionSource: MutableInteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "press"
    )
    return this.scale(pressScale)
}
