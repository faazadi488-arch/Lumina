package com.example.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AmbientSoundType
import com.example.data.ReaderSettings
import com.example.engine.TtsUiState
import com.example.ui.theme.ReaderThemePreset

/**
 * Floating collapsible bottom control menu that automatically slides up whenever
 * Text-to-Speech starts. Can be hidden into a discreet glowing pill (by tapping Hide
 * or swiping down) and summoned back anytime (by tapping the pill or swiping up).
 */
@Composable
fun FloatingTtsMiniMenu(
    visible: Boolean,
    collapsed: Boolean,
    ttsState: TtsUiState,
    totalParagraphs: Int,
    settings: ReaderSettings,
    theme: ReaderThemePreset,
    onCollapse: () -> Unit,
    onExpand: () -> Unit,
    onDismissCompletely: () -> Unit,
    onPlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onSleepTimer: (Int) -> Unit,
    onCycleAmbient: (AmbientSoundType) -> Unit,
    onToggleGlow: () -> Unit,
    onToggleAutoNext: () -> Unit,
    onOpenFullAudioStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier
    ) {
        if (collapsed) {
            // Compact discreet pill to summon the TTS controls back with one tap or swipe up
            var dragY by remember { mutableFloatStateOf(0f) }
            Surface(
                onClick = onExpand,
                shape = CircleShape,
                color = theme.surface.copy(alpha = 0.96f),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .padding(bottom = 12.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragY = 0f },
                            onVerticalDrag = { _, delta -> dragY += delta },
                            onDragEnd = {
                                if (dragY < -40f) onExpand()
                                dragY = 0f
                            }
                        )
                    }
                    .testTag("tts_mini_summon_pill")
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (ttsState.isPlaying) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                        contentDescription = "Show audio controls",
                        tint = theme.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = buildString {
                            append(if (ttsState.isPlaying) "Speaking" else "Paused")
                            append(" · ${String.format("%.1f", settings.ttsSpeed)}×")
                            if (ttsState.sleepSecondsRemaining > 0) {
                                append(" · ${ttsState.sleepSecondsRemaining / 60}m")
                            }
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = theme.ink,
                        fontWeight = FontWeight.Medium
                    )
                    Icon(
                        Icons.Rounded.KeyboardArrowUp,
                        contentDescription = "Summon TTS menu",
                        tint = theme.mutedInk,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else {
            // Full comfortable mini-menu with swipe-down to hide
            var dragY by remember { mutableFloatStateOf(0f) }
            Surface(
                color = theme.surface.copy(alpha = 0.98f),
                tonalElevation = 8.dp,
                shadowElevation = 12.dp,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragY = 0f },
                            onVerticalDrag = { _, delta -> dragY += delta },
                            onDragEnd = {
                                if (dragY > 60f) onCollapse()
                                dragY = 0f
                            }
                        )
                    }
                    .testTag("tts_mini_menu_card")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Drag handle
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(theme.mutedInk.copy(alpha = 0.35f))
                    )

                    // Status + Hide / More / Close row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = if (ttsState.isPlaying) theme.accent else theme.mutedInk,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val wordSnippet = ttsState.activeWord.takeIf { it.isNotBlank() }?.let { " · \"$it\"" }.orEmpty()
                            Text(
                                text = "Read Aloud · P${(ttsState.paragraphIndex + 1).coerceAtMost(totalParagraphs.coerceAtLeast(1))}/${totalParagraphs.coerceAtLeast(1)}$wordSnippet",
                                color = theme.ink,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (ttsState.sleepSecondsRemaining > 0) {
                                Text(
                                    text = "Sleep timer: ${ttsState.sleepSecondsRemaining / 60}m ${ttsState.sleepSecondsRemaining % 60}s",
                                    color = theme.accent,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        IconButton(onClick = onOpenFullAudioStudio) {
                            Icon(Icons.Rounded.Tune, contentDescription = "More TTS options", tint = theme.ink, modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = onCollapse, modifier = Modifier.testTag("tts_mini_hide_button")) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Hide audio menu", tint = theme.ink, modifier = Modifier.size(22.dp))
                        }
                        IconButton(onClick = onDismissCompletely, modifier = Modifier.testTag("tts_mini_close_button")) {
                            Icon(Icons.Rounded.Close, contentDescription = "Stop & close audio menu", tint = theme.mutedInk, modifier = Modifier.size(18.dp))
                        }
                    }

                    // Comfortable Transport Controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onPrev) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous paragraph", tint = theme.ink, modifier = Modifier.size(26.dp))
                        }
                        FilledIconButton(
                            onClick = onPlayPause,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = theme.accent,
                                contentColor = Color(0xFF201500)
                            ),
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("tts_mini_play_pause")
                        ) {
                            Icon(
                                imageVector = if (ttsState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (ttsState.isPlaying) "Pause audio" else "Resume audio",
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        IconButton(onClick = onNext) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next paragraph", tint = theme.ink, modifier = Modifier.size(26.dp))
                        }
                    }

                    // Quick Speed, Sleep Timer, Ambient & Glow Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(0.8f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { spd ->
                            val selected = kotlin.math.abs(settings.ttsSpeed - spd) < 0.08f
                            FilterChip(
                                selected = selected,
                                onClick = { onSpeedChange(spd) },
                                label = { Text("${if (spd % 1f == 0f) spd.toInt() else spd}×") }
                            )
                        }
                        val nextSleep = when {
                            ttsState.sleepSecondsRemaining == 0 -> 15
                            ttsState.sleepSecondsRemaining <= 16 * 60 -> 30
                            else -> 0
                        }
                        FilterChip(
                            selected = ttsState.sleepSecondsRemaining > 0,
                            onClick = { onSleepTimer(nextSleep) },
                            leadingIcon = { Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = {
                                Text(
                                    if (ttsState.sleepSecondsRemaining > 0) "${(ttsState.sleepSecondsRemaining + 59) / 60}m"
                                    else "Sleep"
                                )
                            }
                        )
                        val ambientEntries = AmbientSoundType.entries
                        val nextAmbient = ambientEntries[(ambientEntries.indexOf(settings.ambientSound) + 1) % ambientEntries.size]
                        FilterChip(
                            selected = settings.ambientSound != AmbientSoundType.NONE,
                            onClick = { onCycleAmbient(nextAmbient) },
                            label = { Text(if (settings.ambientSound == AmbientSoundType.NONE) "Ambient" else settings.ambientSound.label) }
                        )
                        FilterChip(
                            selected = settings.ttsAutoNextChapter,
                            onClick = onToggleAutoNext,
                            leadingIcon = { Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Auto-Next") },
                            modifier = Modifier.testTag("tts_mini_autonext_chip")
                        )
                        FilterChip(
                            selected = settings.ttsGlowEnabled,
                            onClick = onToggleGlow,
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Glow") }
                        )
                    }
                }
            }
        }
    }
}
