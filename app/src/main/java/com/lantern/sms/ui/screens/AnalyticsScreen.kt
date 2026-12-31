package com.lantern.sms.ui.screens

import com.lantern.sms.ui.skins.screenBackground
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lantern.sms.domain.AnalyticsSnapshot
import com.lantern.sms.ui.theme.LocalLanternPalette

/**
 * On-device ML & statistical messaging analytics powered by Rust (`lantern_core`).
 * Zero network calls, zero third-party telemetry.
 */
@Composable
fun AnalyticsScreen(
    snapshot: AnalyticsSnapshot,
    loading: Boolean,
    configuredDelayMinutes: Int,
    onRefresh: () -> Unit,
    onAddAllowList: (String, String) -> Unit,
    onApplyRecommendedDelay: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalLanternPalette.current
    var searchQuery by remember { mutableStateOf("") }
    val query = searchQuery.trim()

    LaunchedEffect(Unit) { onRefresh() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .screenBackground()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = palette.textPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Insights & ML analytics", style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
                Text(
                    text = if (snapshot.computedInRust) "On-device Rust engine" else "On-device analytics",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.lampAmber
                )
            }
            IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                if (loading) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                else Icon(Icons.Rounded.Refresh, "Refresh analytics", tint = palette.textSecondary)
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            singleLine = true,
            label = { Text("Search insights", color = palette.textSecondary) },
            placeholder = { Text("Try messages, reply time, rhythm or recommendations") },
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = palette.textPrimary,
                unfocusedTextColor = palette.textPrimary,
                focusedBorderColor = palette.lampAmber,
                unfocusedBorderColor = palette.hairline,
                focusedLabelColor = palette.lampAmber,
                unfocusedLabelColor = palette.textSecondary,
                cursorColor = palette.lampAmber
            )
        )

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (query.isEmpty() || listOf("message", "unread", "ai reply", "count").any { it.contains(query, true) || query.contains(it, true) }) item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricCard("Messages", snapshot.totalMessages.toString(), Modifier.weight(1f))
                    MetricCard("Unread", snapshot.unreadCount.toString(), Modifier.weight(1f))
                    MetricCard("AI replies", snapshot.totalAiReplies.toString(), Modifier.weight(1f))
                }
            }

            if (query.isEmpty() || listOf("median reply", "peak hour", "sentiment", "response").any { it.contains(query, true) || query.contains(it, true) }) item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricCard(
                        "Median reply",
                        if (snapshot.medianReplyMinutes > 0) "${snapshot.medianReplyMinutes.toInt()}m" else "—",
                        Modifier.weight(1f)
                    )
                    MetricCard("Peak hour", "${snapshot.peakHourOfDay}:00", Modifier.weight(1f))
                    MetricCard(
                        "Sentiment",
                        when {
                            snapshot.overallSentiment > 0.15 -> "Positive"
                            snapshot.overallSentiment < -0.15 -> "Tense"
                            else -> "Neutral"
                        },
                        Modifier.weight(1f)
                    )
                }
            }

            // Hourly activity histogram
            if (query.isEmpty() || listOf("rhythm", "hour", "activity", "message").any { it.contains(query, true) || query.contains(it, true) }) item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceElevated)
                        .padding(14.dp)
                ) {
                    Text("24-hour message rhythm", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                    Spacer(Modifier.height(10.dp))
                    val maxVal = (snapshot.hourlyDistribution.maxOrNull() ?: 1).coerceAtLeast(1)
                    Canvas(modifier = Modifier.fillMaxWidth().height(92.dp)) {
                        val barW = size.width / 24f
                        snapshot.hourlyDistribution.forEachIndexed { idx, count ->
                            val frac = count.toFloat() / maxVal.toFloat()
                            val h = (frac * (size.height - 8f)).coerceAtLeast(if (count > 0) 4f else 1.5f)
                            drawRoundRect(
                                color = if (idx == snapshot.peakHourOfDay) palette.lampAmber
                                else palette.aiGlassEdge.copy(alpha = 0.55f),
                                topLeft = Offset(idx * barW + 2f, size.height - h),
                                size = Size((barW - 4f).coerceAtLeast(2f), h),
                                cornerRadius = CornerRadius(4f, 4f)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("00:00", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        Text("12:00", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                        Text("23:00", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                    }
                }
            }

            if (snapshot.actionableRecommendations.isNotEmpty() &&
                (query.isEmpty() || listOf("recommendation", "delay", "suggestion").any { it.contains(query, true) || query.contains(it, true) })) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.surfaceElevated)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Personalized recommendations", style = MaterialTheme.typography.titleMedium, color = palette.lampAmber)
                        snapshot.actionableRecommendations.forEach { rec ->
                            Text("• $rec", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                        }
                        if (snapshot.recommendedGlobalDelayMinutes != configuredDelayMinutes) {
                            TextButton(
                                onClick = { onApplyRecommendedDelay(snapshot.recommendedGlobalDelayMinutes) }
                            ) {
                                Text(
                                    "Apply suggested delay (${snapshot.recommendedGlobalDelayMinutes}m)",
                                    color = palette.lampAmber
                                )
                            }
                        }
                    }
                }
            }

            if (snapshot.topKeywords.isNotEmpty() &&
                (query.isEmpty() || listOf("topic", "keyword", "frequent").any { it.contains(query, true) || query.contains(it, true) })) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.surfaceElevated)
                            .padding(14.dp)
                    ) {
                        Text("Frequent topics", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            snapshot.topKeywords.joinToString("  •  "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.aiGlassEdge
                        )
                    }
                }
            }

            if (snapshot.contactInsights.isNotEmpty()) {
                item {
                    Text(
                        "Contact urgency & neglect model",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary
                    )
                }
                items(snapshot.contactInsights, key = { it.address }) { ci ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.surfaceElevated)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(ci.displayName, style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                            Text(
                                "Urgency ${(ci.urgencyScore * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (ci.urgencyScore >= 0.6) palette.danger else palette.textSecondary
                            )
                        }
                        Text(
                            "${ci.incomingCount} in / ${ci.outgoingCount} out • Avg reply ${ci.avgResponseMinutes.toInt()}m • Neglect risk ${(ci.neglectRisk * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                        if (ci.recommendAllowList) {
                            Spacer(Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    ci.recommendationReason,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = palette.lampAmber,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = { onAddAllowList(ci.displayName, ci.address) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.lampAmber,
                                        contentColor = Color(0xFF1A1106)
                                    )
                                ) {
                                    Text("Allow")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    val palette = LocalLanternPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceElevated)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = palette.lampAmber)
        Text(label, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
    }
}
