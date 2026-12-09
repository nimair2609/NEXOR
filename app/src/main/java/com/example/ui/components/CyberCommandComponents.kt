package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.NexorDivider

/**
 * Borderless Cyber Command section block on transparent black canvas with subtle divider separation.
 * Removes decorative card boxes, shadows, and nested rectangles while preserving full layout structure.
 */
@Composable
fun CyberCommandCard(
    modifier: Modifier = Modifier,
    isHighlighted: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    @Suppress("UNUSED_PARAMETER") containerColor: Color = Color.Transparent,
    showBottomDivider: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val dividerColor by animateColorAsState(
        targetValue = if (isHighlighted) accentColor.copy(alpha = 0.45f) else colorScheme.outline.copy(alpha = 0.85f),
        animationSpec = tween(durationMillis = 200),
        label = "cyberSectionDivider"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            content = content
        )
        if (showBottomDivider) {
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = dividerColor, thickness = 1.dp)
        }
    }
}

/**
 * Clean unboxed horizontal divider matching the Cyber Command #123D24 rule.
 */
@Composable
fun CyberHorizontalDivider(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.outline
) {
    HorizontalDivider(
        color = color,
        thickness = 1.dp,
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * Minimal non-wrapping cyber status tag with subtle translucent tint (no heavy box clutter).
 */
@Composable
fun CyberBadge(
    text: String,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
    outlined: Boolean = false
) {
    Surface(
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(6.dp),
        border = if (outlined) BorderStroke(1.dp, color.copy(alpha = 0.4f)) else null,
        modifier = modifier
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            softWrap = false,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/**
 * Minimalist borderless section header with unboxed neon-green icon, crisp heading,
 * horizontal hairline separator, and optional non-wrapping badge.
 */
@Composable
fun CyberSectionHeader(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    badgeText: String? = null,
    badgeColor: Color = MaterialTheme.colorScheme.primary
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = colorScheme.primary,
                letterSpacing = 0.8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.width(10.dp))
            HorizontalDivider(
                color = colorScheme.outline.copy(alpha = 0.85f),
                thickness = 1.dp,
                modifier = Modifier.weight(1f)
            )
            if (!badgeText.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                CyberBadge(text = badgeText, color = badgeColor)
            }
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = colorScheme.onSurfaceVariant,
                lineHeight = 15.sp,
                modifier = Modifier.padding(start = 26.dp)
            )
        }
    }
}

/**
 * Borderless selectable option row on transparent background.
 * Keeps circular radio indicator & smooth neon-green active typography without rectangular card clutter.
 */
@Composable
fun CyberSelectableOptionRow(
    title: String,
    description: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    testTagName: String? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    val titleColor by animateColorAsState(
        targetValue = if (isSelected) colorScheme.primary else colorScheme.onSurface,
        animationSpec = tween(durationMillis = 160),
        label = "optionTitle"
    )
    val indicatorColor by animateColorAsState(
        targetValue = if (isSelected) colorScheme.primary else colorScheme.outline.copy(alpha = 0.9f),
        animationSpec = tween(durationMillis = 160),
        label = "optionIndicator"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isSelected) colorScheme.primary.copy(alpha = 0.06f) else Color.Transparent)
            .clickable(onClick = onClick)
            .let { if (testTagName != null) it.testTag(testTagName) else it }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(26.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (isSelected) colorScheme.primary else Color.Transparent)
            )
            Spacer(modifier = Modifier.width(6.dp))
            RadioButton(
                selected = isSelected,
                onClick = onClick,
                colors = RadioButtonDefaults.colors(
                    selectedColor = colorScheme.primary,
                    unselectedColor = indicatorColor
                ),
                modifier = Modifier.minimumInteractiveComponentSize()
            )
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                        color = titleColor,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = if (badgeText != null) 8.dp else 0.dp)
                    )
                    if (badgeText != null) {
                        CyberBadge(
                            text = badgeText,
                            color = colorScheme.primary
                        )
                    }
                }
                if (description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = description,
                        fontSize = 11.sp,
                        color = colorScheme.onSurfaceVariant,
                        lineHeight = 16.sp
                    )
                }
            }
        }
        HorizontalDivider(
            color = colorScheme.outline.copy(alpha = 0.35f),
            thickness = 0.5.dp,
            modifier = Modifier.padding(start = 54.dp)
        )
    }
}

/**
 * Full-width readable dropdown selector using ExposedDropdownMenuBox with functional outline only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> CyberDropdownSelector(
    label: String,
    selectedValue: T,
    options: List<Pair<T, String>>,
    onOptionSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    anchorTestTag: String? = null,
    optionTestTagPrefix: String? = null
) {
    val colorScheme = MaterialTheme.colorScheme
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selectedValue }?.second ?: selectedValue.toString()

    Column(modifier = modifier.fillMaxWidth()) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                color = colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (expanded) colorScheme.primary else colorScheme.outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    .clip(RoundedCornerShape(12.dp))
                    .let { if (anchorTestTag != null) it.testTag(anchorTestTag) else it }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = selectedLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = "Select $label",
                        tint = colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = colorScheme.surface,
                modifier = Modifier
                    .exposedDropdownSize(matchTextFieldWidth = true)
                    .widthIn(min = 240.dp)
                    .border(1.dp, colorScheme.primary.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
            ) {
                options.forEach { (optionValue, optionLabel) ->
                    val isCurrent = optionValue == selectedValue
                    DropdownMenuItem(
                        text = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = optionLabel,
                                    fontSize = 13.sp,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurrent) colorScheme.primary else colorScheme.onSurface,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp)
                                )
                                if (isCurrent) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(colorScheme.primary.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = colorScheme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        },
                        onClick = {
                            onOptionSelected(optionValue)
                            expanded = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .background(
                                if (isCurrent) colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent
                            )
                            .let {
                                if (optionTestTagPrefix != null) {
                                    it.testTag("${optionTestTagPrefix}_${optionValue}")
                                } else {
                                    it
                                }
                            }
                    )
                }
            }
        }
    }
}

@Composable
fun cyberOutlinedTextFieldColors(): TextFieldColors {
    val colorScheme = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colorScheme.primary,
        unfocusedBorderColor = NexorDivider,
        focusedLabelColor = colorScheme.primary,
        unfocusedLabelColor = colorScheme.onSurfaceVariant,
        focusedTextColor = colorScheme.onSurface,
        unfocusedTextColor = colorScheme.onSurface,
        focusedContainerColor = colorScheme.surface,
        unfocusedContainerColor = colorScheme.surface,
        cursorColor = colorScheme.primary,
        focusedPlaceholderColor = colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
        unfocusedPlaceholderColor = colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    )
}
