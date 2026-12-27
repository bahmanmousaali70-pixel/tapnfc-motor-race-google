package com.example.game.ui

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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsScore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.model.CameraMode
import com.example.game.model.GameMode
import com.example.game.model.GraphicsQuality
import com.example.game.model.HudState
import com.example.ui.theme.DuskIndigo
import com.example.ui.theme.DuskSurface
import com.example.ui.theme.MistWhite
import com.example.ui.theme.OceanTeal
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.SunsetAmber
import com.example.ui.theme.SunsetCoral
import com.example.ui.theme.SunsetGold

@Composable
fun MainMenuOverlay(
    hud: HudState,
    onStartRace: () -> Unit,
    onStartFreeRoam: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            DuskIndigo.copy(alpha = 0.84f),
                            DuskIndigo.copy(alpha = 0.35f),
                            Color.Transparent,
                        )
                    )
                )
                .safeDrawingPadding()
                .padding(horizontal = 28.dp, vertical = 22.dp),
        ) {
            // Left-aligned in RTL = right side, keeping the live sunset 3D motorcycle showcase totally visible!
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .widthIn(max = 340.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "غروب سرعت",
                    color = MistWhite,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "مسابقه موتورسواری ساحلی • آفلاین",
                    color = SunsetGold,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Button(
                    onClick = onStartRace,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SunsetAmber,
                        contentColor = DuskIndigo,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("start_race_button"),
                ) {
                    Icon(Icons.Filled.SportsScore, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("شروع مسابقه", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = onStartFreeRoam,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = OceanTeal,
                        contentColor = DuskIndigo,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("start_roam_button"),
                ) {
                    Icon(Icons.Filled.Explore, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("شروع آزادگردی", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("open_settings_button"),
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null, tint = MistWhite, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("تنظیمات گرافیک و صدا", color = MistWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Bottom subtle quality & offline badge
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DuskIndigo.copy(alpha = 0.62f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "کیفیت: ${qualityLabelFa(hud.quality)}",
                    color = SlateMuted,
                    fontSize = 11.sp,
                )
                Text(text = "•", color = SunsetAmber, fontSize = 11.sp)
                Text(
                    text = "بدون نیاز به اینترنت",
                    color = SunsetGold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
fun PauseOverlay(
    hud: HudState,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onOpenSettings: () -> Unit,
    onMainMenu: () -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DuskIndigo.copy(alpha = 0.72f))
                .safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 280.dp, max = 360.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(DuskSurface)
                    .border(1.dp, SunsetAmber.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("توقف بازی", color = MistWhite, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = if (hud.mode == GameMode.RACE) "مسابقه • دور ${hud.lap}/${hud.totalLaps}" else "حالت آزادگردی",
                    color = SunsetGold,
                    fontSize = 13.sp,
                )
                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = onResume,
                    colors = ButtonDefaults.buttonColors(containerColor = SunsetAmber, contentColor = DuskIndigo),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("resume_button"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("ادامه", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onRestart,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("restart_button"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = MistWhite)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("شروع مجدد", color = MistWhite)
                }

                OutlinedButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("pause_settings_button"),
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null, tint = MistWhite)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("تنظیمات", color = MistWhite)
                }

                OutlinedButton(
                    onClick = onMainMenu,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("main_menu_button"),
                ) {
                    Text("منوی اصلی", color = SlateMuted)
                }
            }
        }
    }
}

@Composable
fun SettingsOverlay(
    quality: GraphicsQuality,
    soundEnabled: Boolean,
    onSelectQuality: (GraphicsQuality) -> Unit,
    onToggleSound: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DuskIndigo.copy(alpha = 0.78f))
                .safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 320.dp, max = 460.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(DuskSurface)
                    .border(1.dp, SunsetAmber.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("تنظیمات بازی", color = MistWhite, fontSize = 22.sp, fontWeight = FontWeight.Bold)

                Text("کیفیت گرافیک", color = SunsetGold, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GraphicsQuality.entries.forEach { q ->
                        val selected = q == quality
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(54.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) SunsetAmber else DuskIndigo)
                                .border(1.dp, if (selected) SunsetGold else MistWhite.copy(alpha = 0.2f), RoundedCornerShape(14.dp))
                                .clickable { onSelectQuality(q) }
                                .testTag("quality_${q.storageKey}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = qualityLabelFa(q),
                                color = if (selected) DuskIndigo else MistWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                Text("صدای موتور و افکت", color = SunsetGold, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(true to "روشن", false to "خاموش").forEach { (valBool, label) ->
                        val selected = soundEnabled == valBool
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (selected) OceanTeal else DuskIndigo)
                                .clickable { onToggleSound(valBool) }
                                .testTag("sound_${if (valBool) "on" else "off"}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = if (selected) DuskIndigo else MistWhite,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.buttonColors(containerColor = SunsetCoral, contentColor = MistWhite),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_close_button"),
                ) {
                    Text("تأیید و بستن", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun RaceFinishedOverlay(
    hud: HudState,
    onRestart: () -> Unit,
    onMainMenu: () -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DuskIndigo.copy(alpha = 0.78f))
                .safeDrawingPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 320.dp, max = 440.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(DuskSurface)
                    .border(1.5.dp, SunsetGold.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = SunsetGold, modifier = Modifier.size(38.dp))
                Text("پایان مسابقه!", color = MistWhite, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = "رتبه شما: ${hud.rank} از ${hud.totalRacers}  •  زمان: ${formatRaceTime(hud.raceTimeSec)}",
                    color = SunsetAmber,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))

                hud.results.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (row.isPlayer) SunsetAmber.copy(alpha = 0.22f) else DuskIndigo.copy(alpha = 0.6f))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${row.rank}.", color = SunsetGold, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(row.colorArgb)))
                            Text(
                                row.nameFa,
                                color = if (row.isPlayer) SunsetGold else MistWhite,
                                fontSize = 13.sp,
                                fontWeight = if (row.isPlayer) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                        Text(formatRaceTime(row.timeSec), color = SlateMuted, fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onRestart,
                        colors = ButtonDefaults.buttonColors(containerColor = SunsetAmber, contentColor = DuskIndigo),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("finish_restart_button"),
                    ) {
                        Text("مسابقه دوباره", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onMainMenu,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("finish_menu_button"),
                    ) {
                        Text("منوی اصلی", color = MistWhite)
                    }
                }
            }
        }
    }
}

fun qualityLabelFa(q: GraphicsQuality): String = when (q) {
    GraphicsQuality.LOW -> "ساده"
    GraphicsQuality.MEDIUM -> "متوسط"
    GraphicsQuality.HIGH -> "بالا"
}

@Suppress("unused")
fun cameraLabelFa(c: CameraMode): String = when (c) {
    CameraMode.CHASE_CLOSE -> "تعقیبی نزدیک"
    CameraMode.CHASE_WIDE -> "تعقیبی باز"
    CameraMode.ONBOARD -> "روی فرمان"
    CameraMode.ACTION_SIDE -> "سینمایی"
}
