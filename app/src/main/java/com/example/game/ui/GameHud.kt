package com.example.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.model.ControlInput
import com.example.game.model.GameMode
import com.example.game.model.GamePhase
import com.example.game.model.HudState
import com.example.game.model.RoadZone
import com.example.ui.theme.BrakeCrimson
import com.example.ui.theme.DuskIndigo
import com.example.ui.theme.MistWhite
import com.example.ui.theme.OceanTeal
import com.example.ui.theme.RacingGreen
import com.example.ui.theme.SunsetAmber
import com.example.ui.theme.SunsetCoral
import com.example.ui.theme.SunsetGold
import com.example.game.world.RoadNetwork
import kotlin.math.roundToInt

/**
 * Fullscreen non-selectable racing HUD with EXACTLY FOUR multi-touch driving buttons:
 * Left (چپ), Right (راست), Brake (ترمز), Throttle (گاز).
 */
@Composable
fun GameHudOverlay(
    roadNetwork: RoadNetwork,
    hud: HudState,
    onInputChanged: (ControlInput) -> Unit,
    onCycleCamera: () -> Unit,
    onToggleMute: () -> Unit,
    onPause: () -> Unit,
) {
    var leftRect by remember { mutableStateOf(IntRect.Zero) }
    var rightRect by remember { mutableStateOf(IntRect.Zero) }
    var brakeRect by remember { mutableStateOf(IntRect.Zero) }
    var gasRect by remember { mutableStateOf(IntRect.Zero) }
    var rootOffset by remember { mutableStateOf(Offset.Zero) }

    var activeInput by remember { mutableStateOf(ControlInput()) }

    DisableSelection {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    rootOffset = coords.positionInRoot()
                }
                // Single unified multi-touch pointer tracker: allows holding GAS + LEFT simultaneously
                // or sliding thumb fluidly between LEFT and RIGHT with ZERO text selection or lag!
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            var l = false
                            var r = false
                            var b = false
                            var g = false

                            for (change in event.changes) {
                                if (!change.pressed) continue
                                val px = (rootOffset.x + change.position.x).roundToInt()
                                val py = (rootOffset.y + change.position.y).roundToInt()
                                // Generous ergonomic hit padding around each of the 4 controls
                                if (leftRect.inflate(18).contains(androidx.compose.ui.unit.IntOffset(px, py))) l = true
                                if (rightRect.inflate(18).contains(androidx.compose.ui.unit.IntOffset(px, py))) r = true
                                if (brakeRect.inflate(18).contains(androidx.compose.ui.unit.IntOffset(px, py))) b = true
                                if (gasRect.inflate(18).contains(androidx.compose.ui.unit.IntOffset(px, py))) g = true
                            }

                            val next = ControlInput(left = l, right = r, brake = b, throttle = g)
                            if (next != activeInput) {
                                activeInput = next
                                onInputChanged(next)
                            }
                            @Suppress("UNUSED_VARIABLE")
                            val ids: List<PointerId> = event.changes.map { it.id }
                        }
                    }
                }
                .safeDrawingPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            // === TOP LEFT: MINIMAP ===
            MinimapOverlay(
                roadNetwork = roadNetwork,
                hud = hud,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .testTag("minimap_overlay"),
            )

            // === TOP CENTER: RACE STATS / ZONE / WARNING ===
            Column(
                modifier = Modifier.align(Alignment.TopCenter),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(DuskIndigo.copy(alpha = 0.62f))
                        .border(1.dp, MistWhite.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (hud.mode == GameMode.RACE) {
                        StatChip(label = "رتبه", value = "${hud.rank}/${hud.totalRacers}", accent = SunsetGold)
                        StatChip(label = "دور", value = "${hud.lap}/${hud.totalLaps}", accent = OceanTeal)
                        StatChip(label = "زمان", value = formatRaceTime(hud.raceTimeSec), accent = MistWhite)
                    } else {
                        Text(
                            text = zoneLabelFa(hud.activeZone),
                            color = SunsetGold,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                // Subtle action badges (wheelie / drift / sharp turn warning / wrong way)
                Spacer(modifier = Modifier.height(6.dp))
                if (hud.wrongWay) {
                    AlertPill(text = "مسیر اشتباه!", color = BrakeCrimson)
                } else if (hud.sharpTurnSign != 0) {
                    AlertPill(
                        text = if (hud.sharpTurnSign > 0) "پیچ تند به راست ↱" else "↰ پیچ تند به چپ",
                        color = SunsetAmber,
                    )
                } else if (hud.isWheelie) {
                    AlertPill(text = "ویلی!", color = SunsetGold)
                } else if (hud.isDrifting) {
                    AlertPill(text = "دریفت!", color = OceanTeal)
                }
            }

            // === TOP RIGHT: COMPACT ACTION ICONS (Camera, Mute, Pause) ===
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(RoundedCornerShape(16.dp))
                    .background(DuskIndigo.copy(alpha = 0.56f))
                    .border(1.dp, MistWhite.copy(alpha = 0.14f), RoundedCornerShape(16.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onCycleCamera,
                    modifier = Modifier.testTag("camera_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Videocam,
                        contentDescription = "تغییر دوربین",
                        tint = SunsetAmber,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(
                    onClick = onToggleMute,
                    modifier = Modifier.testTag("mute_button"),
                ) {
                    Icon(
                        imageVector = if (hud.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                        contentDescription = "قطع و وصل صدا",
                        tint = MistWhite,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(
                    onClick = onPause,
                    modifier = Modifier.testTag("pause_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Pause,
                        contentDescription = "توقف بازی",
                        tint = MistWhite,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            // === COUNTDOWN OVERLAY (3 - 2 - 1 - حرکت!) ===
            if (hud.phase == GamePhase.COUNTDOWN) {
                Box(modifier = Modifier.align(Alignment.Center)) {
                    Text(
                        text = if (hud.countdownValue > 0) hud.countdownValue.toString() else "حرکت!",
                        color = if (hud.countdownValue > 0) SunsetGold else RacingGreen,
                        fontSize = 78.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(DuskIndigo.copy(alpha = 0.55f))
                            .border(3.dp, SunsetAmber, CircleShape)
                            .padding(horizontal = 36.dp, vertical = 14.dp),
                    )
                }
            }

            // === BOTTOM CENTER: SLEEK SPEEDOMETER & RPM ARC ===
            SpeedometerGauge(
                speedKmh = hud.speedKmh,
                gear = hud.gear,
                rpmRatio = hud.rpmRatio,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp),
            )

            // === EXACTLY FOUR DRIVING CONTROLS ===
            // Bottom-Left: LEFT & RIGHT
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 8.dp, start = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                DrivingButton(
                    label = "چپ",
                    pressed = activeInput.left,
                    accentColor = SunsetAmber,
                    modifier = Modifier
                        .size(width = 88.dp, height = 82.dp)
                        .testTag("btn_left")
                        .onGloballyPositioned { coords ->
                            val p = coords.positionInRoot()
                            leftRect = IntRect(
                                left = p.x.roundToInt(),
                                top = p.y.roundToInt(),
                                right = (p.x + coords.size.width).roundToInt(),
                                bottom = (p.y + coords.size.height).roundToInt(),
                            )
                        },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "چرخش به چپ",
                        tint = MistWhite,
                        modifier = Modifier.size(38.dp),
                    )
                }

                DrivingButton(
                    label = "راست",
                    pressed = activeInput.right,
                    accentColor = SunsetAmber,
                    modifier = Modifier
                        .size(width = 88.dp, height = 82.dp)
                        .testTag("btn_right")
                        .onGloballyPositioned { coords ->
                            val p = coords.positionInRoot()
                            rightRect = IntRect(
                                left = p.x.roundToInt(),
                                top = p.y.roundToInt(),
                                right = (p.x + coords.size.width).roundToInt(),
                                bottom = (p.y + coords.size.height).roundToInt(),
                            )
                        },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = "چرخش به راست",
                        tint = MistWhite,
                        modifier = Modifier.size(38.dp),
                    )
                }
            }

            // Bottom-Right: BRAKE & THROTTLE
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 8.dp, end = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                DrivingButton(
                    label = "ترمز",
                    pressed = activeInput.brake,
                    accentColor = BrakeCrimson,
                    modifier = Modifier
                        .size(width = 82.dp, height = 74.dp)
                        .testTag("btn_brake")
                        .onGloballyPositioned { coords ->
                            val p = coords.positionInRoot()
                            brakeRect = IntRect(
                                left = p.x.roundToInt(),
                                top = p.y.roundToInt(),
                                right = (p.x + coords.size.width).roundToInt(),
                                bottom = (p.y + coords.size.height).roundToInt(),
                            )
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 30.dp, height = 10.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(BrakeCrimson.copy(alpha = 0.92f)),
                    )
                }

                DrivingButton(
                    label = "گاز",
                    pressed = activeInput.throttle,
                    accentColor = RacingGreen,
                    modifier = Modifier
                        .size(width = 92.dp, height = 98.dp)
                        .testTag("btn_throttle")
                        .onGloballyPositioned { coords ->
                            val p = coords.positionInRoot()
                            gasRect = IntRect(
                                left = p.x.roundToInt(),
                                top = p.y.roundToInt(),
                                right = (p.x + coords.size.width).roundToInt(),
                                bottom = (p.y + coords.size.height).roundToInt(),
                            )
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 16.dp, height = 34.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(SunsetGold, RacingGreen),
                                )
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun DrivingButton(
    label: String,
    pressed: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    iconContent: @Composable () -> Unit,
) {
    val bgAlpha = if (pressed) 0.56f else 0.30f
    val borderColor = if (pressed) accentColor else MistWhite.copy(alpha = 0.32f)
    Box(
        modifier = modifier
            .semantics { contentDescription = label }
            .clip(RoundedCornerShape(22.dp))
            .background(
                if (pressed) accentColor.copy(alpha = bgAlpha)
                else DuskIndigo.copy(alpha = 0.52f),
            )
            .border(width = if (pressed) 2.5.dp else 1.5.dp, color = borderColor, shape = RoundedCornerShape(22.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            iconContent()
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                color = MistWhite.copy(alpha = if (pressed) 1f else 0.88f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun SpeedometerGauge(
    speedKmh: Int,
    gear: Int,
    rpmRatio: Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(width = 132.dp, height = 74.dp)
            .clip(RoundedCornerShape(topStart = 66.dp, topEnd = 66.dp, bottomStart = 18.dp, bottomEnd = 18.dp))
            .background(DuskIndigo.copy(alpha = 0.62f))
            .border(
                1.dp,
                MistWhite.copy(alpha = 0.14f),
                RoundedCornerShape(topStart = 66.dp, topEnd = 66.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            val arcW = size.width
            val arcH = size.height * 1.45f
            val topLeft = Offset(0f, 2.dp.toPx())
            val arcSize = Size(arcW, arcH)

            drawArc(
                color = MistWhite.copy(alpha = 0.18f),
                startAngle = 185f,
                sweepAngle = 170f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
            )

            val sweepColor = when {
                rpmRatio > 0.86f -> BrakeCrimson
                rpmRatio > 0.66f -> SunsetAmber
                else -> OceanTeal
            }
            drawArc(
                color = sweepColor,
                startAngle = 185f,
                sweepAngle = (170f * rpmRatio).coerceAtLeast(4f),
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        Column(
            modifier = Modifier.padding(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = speedKmh.toString(),
                    color = MistWhite,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "G$gear",
                    color = SunsetGold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 3.dp),
                )
            }
            Text(
                text = "km/h",
                color = MistWhite.copy(alpha = 0.68f),
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun StatChip(label: String, value: String, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(text = label, color = MistWhite.copy(alpha = 0.72f), fontSize = 11.sp)
        Text(text = value, color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun AlertPill(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.86f))
            .padding(horizontal = 12.dp, vertical = 3.dp),
    ) {
        Text(text = text, color = DuskIndigo, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

private fun zoneLabelFa(zone: RoadZone): String = when (zone) {
    RoadZone.CIRCUIT -> "پیست مسابقه"
    RoadZone.COAST -> "بلوار ساحلی غروب"
    RoadZone.BRIDGE -> "پل معلق خلیج"
    RoadZone.MOUNTAIN -> "جاده کوهستانی"
    RoadZone.TUNNEL -> "تونل ساحلی"
    RoadZone.CITY -> "مرکز شهر ساحلی"
    RoadZone.CONNECTOR -> "خیابان میانی ساحل"
}

fun formatRaceTime(sec: Float): String {
    val total = sec.coerceAtLeast(0f)
    val mins = (total / 60f).toInt()
    val remSec = (total % 60f).toInt()
    val tenths = ((total - total.toInt()) * 10f).toInt().coerceIn(0, 9)
    return "%d:%02d.%d".format(mins, remSec, tenths)
}

@Suppress("unused")
private val unusedRef = SunsetCoral
