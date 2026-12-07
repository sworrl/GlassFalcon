// GlassFalcon, authored and owned by FalconTechnix.
// Copyright (C) 2026 FalconTechnix.
// SPDX-License-Identifier: GPL-3.0-or-later
//
// Free software released by FalconTechnix under the GNU GPL v3 or later.
// See LICENSE at the repository root or <https://www.gnu.org/licenses/>.

package dev.glassfalcon.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.glassfalcon.core.AuthStepStatus
import dev.glassfalcon.core.AuthTerminalState
import dev.glassfalcon.core.AuthTerminalStep
import dev.glassfalcon.ui.IbmPlexMono

// Cyberpunk Palette
private val NeonCyan   = Color(0xFF00F3FF)
private val NeonGreen  = Color(0xFF00FF66)
private val NeonAmber  = Color(0xFFFFB300)
private val NeonRed    = Color(0xFFFF0055)
private val TerminalBg = Color(0xF2040810)
private val GridBorder = Color(0xFF0D253A)
private val DimText    = Color(0xFF4A5D70)

/**
 * Animated Cyberpunk Terminal sequence presenting real-time DUML hardware authentication,
 * legal token verification, and flight envelope unlocking.
 */
@Composable
fun CyberpunkAuthTerminalOverlay(
    state: AuthTerminalState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.visible) return

    val infiniteTransition = rememberInfiniteTransition(label = "cyberpunkPulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )
    val scanlineY by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "scanlineY",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(TerminalBg)
            .clickable(onClick = onDismiss) // Tap anywhere to dismiss instantly
            .drawBehind {
                // Subtle CRT Scanline effect
                val lineSpacing = 6.dp.toPx()
                var y = 0f
                while (y < size.height) {
                    drawLine(
                        color = Color(0x0800F3FF),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                    y += lineSpacing
                }
                // Sweeping laser scanline
                val laserY = scanlineY * size.height
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, NeonCyan.copy(alpha = 0.25f), Color.Transparent)
                    ),
                    start = Offset(0f, laserY),
                    end = Offset(size.width, laserY),
                    strokeWidth = 2.dp.toPx(),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        // Main Terminal Container
        Box(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxSize(0.92f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xE6060D1A))
                .border(1.dp, NeonCyan.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                .drawBehind {
                    // Sci-fi corner brackets
                    val bracketLen = 20.dp.toPx()
                    val strokeW = 3.dp.toPx()
                    val c = NeonCyan

                    // Top-Left
                    drawLine(c, Offset(0f, 0f), Offset(bracketLen, 0f), strokeW)
                    drawLine(c, Offset(0f, 0f), Offset(0f, bracketLen), strokeW)

                    // Top-Right
                    drawLine(c, Offset(size.width, 0f), Offset(size.width - bracketLen, 0f), strokeW)
                    drawLine(c, Offset(size.width, 0f), Offset(size.width, bracketLen), strokeW)

                    // Bottom-Left
                    drawLine(c, Offset(0f, size.height), Offset(bracketLen, size.height), strokeW)
                    drawLine(c, Offset(0f, size.height), Offset(0f, size.height - bracketLen), strokeW)

                    // Bottom-Right
                    drawLine(c, Offset(size.width, size.height), Offset(size.width - bracketLen, size.height), strokeW)
                    drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - bracketLen), strokeW)
                }
                .padding(16.dp),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Terminal Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (state.isClearedForTakeoff) NeonGreen else NeonCyan.copy(alpha = pulseAlpha))
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "// GLASSFALCON SYS:DIAG // PROTOCOL 0x55 //",
                                color = NeonCyan,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = IbmPlexMono,
                            )
                        }
                        Text(
                            text = state.systemStatusText,
                            color = if (state.isClearedForTakeoff) NeonGreen else DimText,
                            fontSize = 10.sp,
                            fontFamily = IbmPlexMono,
                            modifier = Modifier.padding(start = 16.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0x3300F3FF))
                            .border(1.dp, NeonCyan.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "[ ESC / BYPASS ]",
                            color = NeonCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = IbmPlexMono,
                        )
                    }
                }

                // Grid Divider
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Brush.horizontalGradient(listOf(NeonCyan, Color(0x3300F3FF), Color.Transparent)))
                )
                Spacer(Modifier.height(12.dp))

                // Steps List
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.steps.forEachIndexed { index, step ->
                        StepRow(index = index + 1, step = step, pulseAlpha = pulseAlpha)
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Live Terminal Log Output Box
                LogConsole(logLines = state.logLines)
            }

            // High-Impact "CLEARED FOR TAKEOFF" Overlay
            androidx.compose.animation.AnimatedVisibility(
                visible = state.isClearedForTakeoff,
                enter = fadeIn(tween(300)) + scaleIn(tween(400, easing = FastOutSlowInEasing), initialScale = 0.85f),
                exit = fadeOut(tween(400)) + scaleOut(tween(300), targetScale = 1.1f),
                modifier = Modifier.align(Alignment.Center),
            ) {
                ClearedForTakeoffBanner(pulseAlpha = pulseAlpha)
            }
        }
    }
}

@Composable
private fun StepRow(index: Int, step: AuthTerminalStep, pulseAlpha: Float) {
    val (statusLabel, statusColor, statusBg) = when (step.status) {
        AuthStepStatus.PENDING     -> Triple("WAIT", DimText, Color(0x1A4A5D70))
        AuthStepStatus.IN_PROGRESS -> Triple("SYNC", NeonCyan.copy(alpha = pulseAlpha), Color(0x3300F3FF))
        AuthStepStatus.GO          -> Triple("GO", NeonGreen, Color(0x3300FF66))
        AuthStepStatus.NO_GO       -> Triple("FAIL", NeonRed, Color(0x33FF0055))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0x66081424))
            .border(
                1.dp,
                if (step.status == AuthStepStatus.GO) NeonGreen.copy(alpha = 0.5f)
                else if (step.status == AuthStepStatus.IN_PROGRESS) NeonCyan.copy(alpha = 0.7f)
                else GridBorder,
                RoundedCornerShape(4.dp),
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Index
        Text(
            text = "[%02d]".format(index),
            color = if (step.status == AuthStepStatus.GO) NeonGreen else DimText,
            fontSize = 11.sp,
            fontFamily = IbmPlexMono,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(8.dp))

        // Opcode Tag
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0x3300F3FF))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        ) {
            Text(
                text = step.opCode,
                color = NeonCyan,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = IbmPlexMono,
            )
        }
        Spacer(Modifier.width(10.dp))

        // Title and Detail
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = step.title,
                color = if (step.status == AuthStepStatus.GO) Color.White else Color(0xFFC0D0E0),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = IbmPlexMono,
                maxLines = 1,
            )
            Text(
                text = step.detail,
                color = DimText,
                fontSize = 9.sp,
                fontFamily = IbmPlexMono,
                maxLines = 1,
            )
        }

        // Status Pill
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(3.dp))
                .background(statusBg)
                .border(1.dp, statusColor, RoundedCornerShape(3.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(
                text = statusLabel,
                color = statusColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = IbmPlexMono,
            )
        }
    }
}

@Composable
private fun LogConsole(logLines: List<String>) {
    val listState = rememberLazyListState()

    LaunchedEffect(logLines.size) {
        if (logLines.isNotEmpty()) {
            listState.animateScrollToItem(logLines.size - 1)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(55.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Color(0x9903060C))
            .border(1.dp, GridBorder, RoundedCornerShape(4.dp))
            .padding(6.dp),
    ) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            items(logLines) { line ->
                Text(
                    text = line,
                    color = NeonGreen.copy(alpha = 0.85f),
                    fontSize = 9.sp,
                    fontFamily = IbmPlexMono,
                    lineHeight = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun ClearedForTakeoffBanner(pulseAlpha: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth(0.96f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xF504140C))
            .border(2.dp, NeonGreen.copy(alpha = pulseAlpha), RoundedCornerShape(12.dp))
            .padding(horizontal = 24.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = ">>> ALL SYSTEMS NOMINAL <<<",
                color = NeonCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = IbmPlexMono,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "CLEARED FOR TAKEOFF",
                color = NeonGreen,
                fontSize = 24.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = IbmPlexMono,
                letterSpacing = 3.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "30M ALTITUDE CAP CLEARED · FC-CONFIGURED ENVELOPE ACTIVE · MOTORS READY",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = IbmPlexMono,
            )
        }
    }
}
