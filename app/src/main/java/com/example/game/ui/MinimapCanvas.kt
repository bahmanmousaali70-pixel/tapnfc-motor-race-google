package com.example.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.model.GameMode
import com.example.game.model.HudState
import com.example.ui.theme.DuskIndigo
import com.example.ui.theme.MistWhite
import com.example.ui.theme.OceanTeal
import com.example.ui.theme.SunsetAmber
import com.example.ui.theme.SunsetGold
import com.example.game.world.RoadNetwork
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun MinimapOverlay(
    roadNetwork: RoadNetwork,
    hud: HudState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(DuskIndigo.copy(alpha = 0.62f))
            .border(1.dp, SunsetAmber.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(114.dp)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pad = 10.dp.toPx()
                val minX = roadNetwork.worldMinX
                val maxX = roadNetwork.worldMaxX
                val minZ = roadNetwork.worldMinZ
                val maxZ = roadNetwork.worldMaxZ
                val spanX = (maxX - minX).coerceAtLeast(1f)
                val spanZ = (maxZ - minZ).coerceAtLeast(1f)
                val scale = minOf((size.width - pad * 2f) / spanX, (size.height - pad * 2f) / spanZ)
                val ox = (size.width - spanX * scale) * 0.5f
                val oz = (size.height - spanZ * scale) * 0.5f

                // Map X left-to-right, Z bottom-to-top so North (+Z) is UP on the minimap
                fun mapPt(x: Float, z: Float): Offset = Offset(
                    x = ox + (x - minX) * scale,
                    y = oz + (maxZ - z) * scale,
                )

                // Draw connected interior road first
                for (connPts in roadNetwork.minimapConnectorPoints) {
                    if (connPts.size < 2) continue
                    val p = Path().apply {
                        val first = mapPt(connPts[0].first, connPts[0].second)
                        moveTo(first.x, first.y)
                        for (i in 1 until connPts.size) {
                            val pt = mapPt(connPts[i].first, connPts[i].second)
                            lineTo(pt.x, pt.y)
                        }
                    }
                    drawPath(
                        path = p,
                        color = Color(0xFF7B88A8).copy(alpha = 0.65f),
                        style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }

                // Draw Main Grand Loop
                val mainPts = roadNetwork.minimapMainPoints
                if (mainPts.size > 2) {
                    val path = Path().apply {
                        val first = mapPt(mainPts[0].first, mainPts[0].second)
                        moveTo(first.x, first.y)
                        for (i in 1 until mainPts.size) {
                            val pt = mapPt(mainPts[i].first, mainPts[i].second)
                            lineTo(pt.x, pt.y)
                        }
                        close()
                    }
                    drawPath(
                        path = path,
                        color = MistWhite.copy(alpha = 0.25f),
                        style = Stroke(width = 6.dp.toPx(), join = StrokeJoin.Round),
                    )
                    drawPath(
                        path = path,
                        color = MistWhite.copy(alpha = 0.85f),
                        style = Stroke(width = 2.6.dp.toPx(), join = StrokeJoin.Round),
                    )
                }

                // Start / Finish marker (golden-white checkered dot)
                val startSample = roadNetwork.getStartSample()
                val sp = mapPt(startSample.position.x, startSample.position.z)
                drawCircle(color = Color.Black, radius = 4.6.dp.toPx(), center = sp)
                drawCircle(color = SunsetGold, radius = 3.2.dp.toPx(), center = sp)

                // Active Checkpoint ring in Race Mode
                hud.activeCheckpointXZ?.let { (cx, cz) ->
                    val cp = mapPt(cx, cz)
                    drawCircle(
                        color = OceanTeal,
                        radius = 5.5.dp.toPx(),
                        center = cp,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }

                // Rival rider dots
                for (dot in hud.bikeDots) {
                    if (dot.isPlayer) continue
                    val dp = mapPt(dot.x, dot.z)
                    drawCircle(color = Color(dot.colorArgb), radius = 3.1.dp.toPx(), center = dp)
                    drawCircle(color = Color.Black.copy(alpha = 0.55f), radius = 3.1.dp.toPx(), center = dp, style = Stroke(width = 0.8.dp.toPx()))
                }

                // Player directional arrow triangle
                hud.bikeDots.firstOrNull { it.isPlayer }?.let { player ->
                    val pp = mapPt(player.x, player.z)
                    // Heading 0 -> +Z (up on minimap, so -Y screen)
                    val fx = sin(player.heading)
                    val fy = -cos(player.heading)
                    val rx = -fy
                    val ry = fx
                    val tip = Offset(pp.x + fx * 6.5.dp.toPx(), pp.y + fy * 6.5.dp.toPx())
                    val bl = Offset(pp.x - fx * 4.2.dp.toPx() + rx * 4.2.dp.toPx(), pp.y - fy * 4.2.dp.toPx() + ry * 4.2.dp.toPx())
                    val br = Offset(pp.x - fx * 4.2.dp.toPx() - rx * 4.2.dp.toPx(), pp.y - fy * 4.2.dp.toPx() - ry * 4.2.dp.toPx())
                    val arrow = Path().apply {
                        moveTo(tip.x, tip.y)
                        lineTo(bl.x, bl.y)
                        lineTo(br.x, br.y)
                        close()
                    }
                    drawPath(arrow, color = SunsetAmber)
                    drawPath(arrow, color = MistWhite, style = Stroke(width = 1.dp.toPx(), join = StrokeJoin.Round))
                }
            }
        }

        if (hud.mode == GameMode.RACE) {
            val distText = if (hud.distanceRemainingMeters >= 1000) {
                String.format("%.1f کم مانده", hud.distanceRemainingMeters / 1000f)
            } else {
                "${hud.distanceRemainingMeters} متر مانده"
            }
            Text(
                text = distText,
                color = SunsetGold,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 2.dp),
            )
        } else {
            Text(
                text = "آزادگردی",
                color = OceanTeal,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
