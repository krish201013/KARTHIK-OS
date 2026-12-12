package com.karthik.os

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun KarthikAppIcon(cmp: String, size: Dp, modifier: Modifier = Modifier, shadowDp: Dp = 3.dp) {
    val bmp = remember(cmp, KarthikIcons.version) { KarthikIcons.find(cmp) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                modifier = Modifier.requiredSize(size * (KarthikIcons.TOTAL.toFloat() / KarthikIcons.SIZE.toFloat())),
                filterQuality = FilterQuality.Medium
            )
        } else {
            Box(Modifier.fillMaxSize().clip(KarthikSquircle).background(Color(0xFF8E8E93)))
        }
    }
}

@Composable
fun KarthikFolderTile(children: List<KarthikEntry>, size: Dp, modifier: Modifier = Modifier) {
    val mini = size * 0.25f
    Box(
        modifier
            .size(size)
            .karthikGlass(RoundedCornerShape(size * 0.2237f), elevation = 3.dp)
    ) {
        Column(
            Modifier.fillMaxSize().padding(size * 0.09f),
            verticalArrangement = Arrangement.SpaceEvenly
        ) {
            for (r in 0 until 3) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    for (c in 0 until 3) {
                        val e = children.getOrNull(r * 3 + c)
                        if (e != null) {
                            KarthikAppIcon(e.cmp, mini, shadowDp = 0.dp)
                        } else {
                            Spacer(Modifier.size(mini))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KarthikTile(entry: KarthikEntry, size: Dp, modifier: Modifier = Modifier) {
    if (entry.kind == KarthikKind.APP) {
        KarthikAppIcon(entry.cmp, size, modifier)
    } else {
        KarthikFolderTile(entry.children, size, modifier)
    }
}

@Composable
fun KarthikBadge(count: Int, modifier: Modifier = Modifier) {
    if (LocalKarthikEnv.current.badgeDot) {
        Box(modifier.size(13.dp).background(Color(0xFFFF3B30), CircleShape))
        return
    }
    val text = if (count > 99) "99+" else count.toString()
    Box(
        modifier
            .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
            .background(Color(0xFFFF3B30), RoundedCornerShape(10.dp))
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(text, style = karthikStyle(12, Color.White, FontWeight.SemiBold))
    }
}

/** One home-screen / dock cell: squishy tile, optional label, badge, jiggle and remove button. */
@Composable
fun KarthikHomeCell(
    entry: KarthikEntry,
    label: String,
    cellW: Dp,
    cellH: Dp,
    iconSize: Dp,
    showLabel: Boolean,
    labelSp: Int,
    badge: Int,
    jiggle: Boolean,
    jiggleAngle: () -> Float,
    hidden: Boolean,
    folderTarget: Boolean,
    onTap: (Rect) -> Unit,
    onLongPress: (Rect) -> Unit,
    onRemove: () -> Unit
) {
    val touch = rememberKarthikTouch()
    val holder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val flip = if (entry.id % 2L == 0L) 1f else -1f
    val lift by animateFloatAsState(
        if (folderTarget) 1.14f else 1f,
        kSpring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
        label = "lift"
    )
    Box(
        Modifier.size(cellW, cellH).graphicsLayer { alpha = if (hidden) 0f else 1f },
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier
                .graphicsLayer {
                    rotationZ = if (jiggle) jiggleAngle() * flip * KarthikPhysics.jiggle else 0f
                    scaleX = lift
                    scaleY = lift
                }
                .squishy(
                    touch,
                    enabled = !jiggle,
                    onLongPress = { onLongPress(holder[0]?.boundsInRoot() ?: Rect.Zero) },
                    onTap = { onTap(holder[0]?.boundsInRoot() ?: Rect.Zero) }
                ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.onGloballyPositioned { holder[0] = it }) {
                KarthikTile(entry, iconSize)
                if (badge > 0 && !jiggle) {
                    KarthikBadge(badge, Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-6).dp))
                }
                if (jiggle && entry.kind == KarthikKind.APP) {
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .offset(x = (-7).dp, y = (-7).dp)
                            .size(22.dp)
                            .background(Color(0xE68E8E93), CircleShape)
                            .pointerInput(Unit) { detectTapGestures { onRemove() } },
                        contentAlignment = Alignment.Center
                    ) {
                        BasicText("\u2212", style = karthikStyle(16, Color.White, FontWeight.Bold))
                    }
                }
            }
            if (showLabel) {
                Spacer(Modifier.height(5.dp))
                BasicText(
                    label,
                    modifier = Modifier.width(cellW - 6.dp),
                    style = karthikStyle(labelSp, Color.White, FontWeight.Medium, shadow = true)
                        .copy(textAlign = TextAlign.Center),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun KarthikPageDots(count: Int, current: Int) {
    Row(
        Modifier
            .karthikGlass(RoundedCornerShape(50), elevation = 0.dp)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until count) {
            val on = i == current
            val s by animateDpAsState(
                if (on) 8.dp else 6.dp,
                kSpring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
                label = "dot"
            )
            Box(
                Modifier
                    .size(s)
                    .background(Color.White.copy(alpha = if (on) 0.95f else 0.4f), CircleShape)
            )
        }
    }
}

@Composable
fun KarthikSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onSubmit: () -> Unit = {}
) {
    val touch = rememberKarthikTouch()
    Row(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .karthikGlass(kRound(22.dp), touch, elevation = 0.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(16.dp)) {
            val w = Stroke(width = 2.dp.toPx())
            drawCircle(Color.White.copy(alpha = 0.7f), radius = size.minDimension * 0.34f,
                center = Offset(size.width * 0.42f, size.height * 0.42f), style = w)
            drawLine(Color.White.copy(alpha = 0.7f), Offset(size.width * 0.66f, size.height * 0.66f),
                Offset(size.width * 0.95f, size.height * 0.95f), strokeWidth = 2.dp.toPx())
        }
        Box(Modifier.weight(1f).padding(start = 8.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                BasicText(placeholder, style = karthikStyle(17, Color.White.copy(alpha = 0.6f)))
            }
            val fr = if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = karthikStyle(17, Color.White),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier.fillMaxWidth().then(fr)
            )
        }
        if (value.isNotEmpty()) {
            Box(
                Modifier
                    .size(24.dp)
                    .pointerInput(Unit) { detectTapGestures { onValueChange("") } },
                contentAlignment = Alignment.Center
            ) {
                BasicText("\u2715", style = karthikStyle(14, Color.White.copy(alpha = 0.8f)))
            }
        }
    }
}
