package com.wikiglobal.iconconverter.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun AppearanceControls() {
    val choose = LocalChooseAppearance.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("界面风格", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Appearance.entries.forEach { option ->
                val active = LocalAppearance.current == option
                val palette = interfacePalette(option, isSystemInDarkTheme())
                val monet = option == Appearance.MONET
                val shape = RoundedCornerShape(if (monet) 28.dp else 18.dp)
                val source = remember { MutableInteractionSource() }
                val pressed by source.collectIsPressedAsState()
                val scale by animateFloatAsState(if (pressed) .95f else 1f, spring(.72f, 520f), label = "press")
                Column(
                    Modifier.weight(1f).scale(scale).clip(shape)
                        .background(if (monet) palette.secondaryContainer else palette.surface)
                        .border(if (active) 2.dp else 1.dp, if (active) palette.primary else palette.outlineVariant, shape)
                        .selectable(active, source, LocalIndication.current, role = Role.RadioButton) { choose(option) }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(palette.primary, palette.secondary, palette.tertiary).forEachIndexed { i, color ->
                            Box(Modifier.size(22.dp).background(color,
                                if (monet && i != 1) CircleShape else RoundedCornerShape(if (monet) 4.dp else 7.dp)))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(option.label, Modifier.weight(1f), color = if (monet) palette.onSecondaryContainer else palette.onSurface,
                            style = MaterialTheme.typography.titleMedium)
                        RadioButton(active, null, colors = RadioButtonDefaults.colors(selectedColor = palette.primary, unselectedColor = palette.outline))
                    }
                }
            }
        }
        Text(if (monetUI && android.os.Build.VERSION.SDK_INT >= 31) "界面跟随系统动态配色，桌面图标单独设置。"
            else "仅更改应用界面，不影响桌面图标。", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A miniature sleeve and record, drawn locally without any icon-pack reads. */
@Composable
internal fun PackArtwork(modifier: Modifier) {
    val palette = MaterialTheme.colorScheme
    val monet = monetUI
    val ink = if (monet) palette.primary else Color(0xFF005CE4)
    val highlight = if (monet) palette.primaryContainer else Color(0xFF82C4FF)
    Canvas(modifier) {
        val u = minOf(size.width / 1.52f, size.height / 1.14f)
        translate(center.x - .76f*u, center.y - .50f*u) {
            val disc = Offset(1.02f*u, .5f*u)
            drawCircle(Brush.sweepGradient(listOf(Color.Black, Color(0xFF535563), Color.Black, Color(0xFF33353B), Color.Black), disc), .47f*u, disc)
            repeat(18) { drawCircle(Color.White.copy(.08f), (.20f + .014f*it)*u, disc, style = Stroke(.003f*u)) }
            drawCircle(highlight, .16f*u, disc)
            drawCircle(Color.Black, .03f*u, disc)
            rotate(-7f, Offset(.54f*u,.5f*u)) {
                val corner = CornerRadius(u * if (monet) .28f else .13f)
                drawRoundRect(Color.Black.copy(.10f), Offset(.09f*u,.065f*u), Size(.96f*u,.96f*u), corner)
                drawRoundRect(Brush.linearGradient(listOf(highlight, ink, ink), Offset.Zero, Offset(u,u)),
                    Offset(.06f*u,.02f*u), Size(.96f*u,.96f*u), corner)
                val hub = Offset(.54f*u,.5f*u)
                repeat(6) { i ->
                    rotate(i*60f + 14f, hub) {
                        val a = Offset(.46f*u,.13f*u)
                        val b = Offset(.62f*u,.47f*u)
                        val metal = Brush.linearGradient(listOf(Color.White, Color(0xFF909AB1), Color.White, Color(0xFF414860), Color.White), a, b)
                        drawOval(if (monet) SolidColor(palette.onPrimary) else metal, a, Size(.16f*u,.34f*u))
                    }
                }
            }
        }
    }
}
