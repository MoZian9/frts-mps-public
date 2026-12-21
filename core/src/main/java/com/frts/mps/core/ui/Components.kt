package com.frts.mps.core.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, action: @Composable (() -> Unit)? = null) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
            // The mark lives once per app, on the screen that introduces it. A
            // small copy in every top bar made it appear twice on that screen.
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            action?.invoke()
        }
    }
}

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Palette.Green)
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun SecondaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun CardBox(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

@Composable
fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Palette.InkSoft)
}

@Composable
fun Value(text: String, bold: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal
    )
}

@Composable
fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    hint: String? = null,
    singleLine: Boolean = true,
    numeric: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    error: String? = null
) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            isError = error != null,
            supportingText = when {
                error != null -> ({ Text(error, fontSize = 12.sp, color = Palette.Red) })
                hint != null -> ({ Text(hint, fontSize = 12.sp) })
                else -> null
            },
            singleLine = singleLine,
            // The field must be taller than its own line box, or the bottom of
            // the glyphs is cut off inside the box. This holds at any font
            // scale because it is a minimum, not a fixed height.
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                lineHeight = androidx.compose.ui.unit.TextUnit.Unspecified
            ),
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
            shape = RoundedCornerShape(14.dp),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Palette.Green,
                unfocusedBorderColor = Palette.Green.copy(alpha = 0.55f),
                errorBorderColor = Palette.Red,
                focusedLabelColor = Palette.Green,
                cursorColor = Palette.Green
            ),
            keyboardOptions = if (numeric)
                androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                ) else androidx.compose.foundation.text.KeyboardOptions.Default,
            trailingIcon = trailing
        )
    }
}

@Composable
fun RowItem(name: String, detail: String? = null, value: String? = null, valueColor: Color? = null) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = Palette.InkSoft)
        }
        if (value != null) {
            Text(
                value,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = valueColor ?: MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) Palette.Green.copy(alpha = 0.14f) else Color.Transparent
    val line = if (selected) Palette.Green else MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .padding(end = 8.dp, bottom = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.5.dp, line, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
fun StatusChip(status: String, arabic: Boolean) {
    val (bg, fg) = statusColors(status)
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            statusText(status, arabic),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg
        )
    }
}

fun statusColors(status: String): Pair<Color, Color> = when (status) {
    "pending_review" -> Palette.Amber.copy(alpha = 0.18f) to Color(0xFF7A5A00)
    "approved" -> Palette.Blue.copy(alpha = 0.14f) to Palette.Blue
    "rejected" -> Palette.Red.copy(alpha = 0.12f) to Palette.Red
    "in_review" -> Palette.Blue.copy(alpha = 0.14f) to Palette.Blue
    "platforms_approved" -> Palette.Green.copy(alpha = 0.14f) to Palette.GreenDeep
    "released" -> Palette.Green.copy(alpha = 0.2f) to Palette.GreenDeep
    else -> Palette.Line to Palette.InkSoft
}

fun statusText(status: String, arabic: Boolean): String {
    val s = com.frts.mps.core.i18n.Str
    return when (status) {
        "pending_review" -> s.stPending.of(arabic)
        "approved" -> s.stApproved.of(arabic)
        "rejected" -> s.stRejected.of(arabic)
        "in_review" -> s.stInReview.of(arabic)
        "platforms_approved" -> s.stPlatformsApproved.of(arabic)
        "released" -> s.stReleased.of(arabic)
        "delivered" -> s.stDelivered.of(arabic)
        else -> status
    }
}

@Composable
fun CenteredBox(loading: Boolean, error: String?, onRetry: (() -> Unit)? = null, arabic: Boolean = true) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(28.dp), color = Palette.Green)
        if (error != null) {
            Text(error, color = Palette.Red, textAlign = TextAlign.Center)
            if (onRetry != null) {
                Spacer(Modifier.height(12.dp))
                SecondaryButton(com.frts.mps.core.i18n.Str.retry.of(arabic), onClick = onRetry)
            }
        }
    }
}

fun money(amount: Int, arabic: Boolean): String =
    if (PriceDisplay.hidden) "" else "$amount ${com.frts.mps.core.i18n.Str.egp.of(arabic)}"

/**
 * Prices are shown to every real client, always. This switch exists only so a
 * screenshot for a store page can leave the numbers out without being a drawing:
 * the same composables, with the money left quiet.
 */
object PriceDisplay {
    var hidden: Boolean = false
}

/** The same line, for a beat the studio has not priced yet: never «0». */
fun priceOf(amount: Int, arabic: Boolean): String = when {
    PriceDisplay.hidden -> ""
    amount > 0 -> money(amount, arabic)
    else -> com.frts.mps.core.i18n.Str.priceOnRequest.of(arabic)
}


/** The app's own brand mark, set once at the root and used by every top bar. */
object Brand {
    /** The company's own lockup, used as it was supplied. */
    var mark: androidx.compose.ui.graphics.painter.Painter? = null
    var wordmark: String = "FRTS Media Production"
    var line: String = "Services"
    var badge: String? = null
    var role: String = ""
}

/**
 * The header lockup: the company's own logo exactly as supplied, the company
 * name beside it, and under that either the app's role with the ADMIN badge or
 * the company's short line. One element per screen; no second copy anywhere.
 */
@Composable
fun BrandTitle(height: androidx.compose.ui.unit.Dp = 58.dp, showLine: Boolean = true) {
    val mark = Brand.mark
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (mark != null) {
            Image(
                painter = mark,
                contentDescription = null,
                modifier = Modifier.height(height),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit
            )
            Spacer(Modifier.width(14.dp))
        }
        Column {
            Text(
                Brand.wordmark,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                letterSpacing = 0.4.sp,
                maxLines = 1
            )
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (Brand.role.isNotBlank()) {
                    Text(
                        Brand.role,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.sp,
                        letterSpacing = 0.4.sp,
                        color = Palette.InkSoft
                    )
                } else if (showLine && Brand.line.isNotBlank()) {
                    Text(
                        Brand.line,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.sp,
                        letterSpacing = 0.6.sp,
                        color = Palette.InkSoft
                    )
                }
                val badge = Brand.badge
                if (badge != null) {
                    Spacer(Modifier.width(10.dp))
                    // Fixed height, centred content, no extra font padding: the
                    // word sits in the middle of the pill instead of riding low.
                    Box(
                        modifier = Modifier
                            .height(18.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(Palette.Green)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = badge,
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                lineHeight = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                platformStyle = androidx.compose.ui.text.PlatformTextStyle(
                                    includeFontPadding = false
                                )
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun EmptyState(title: String, hint: String? = null) {
    val mark = Brand.mark
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (mark != null) {
            Image(
                painter = mark,
                contentDescription = null,
                modifier = Modifier.size(72.dp).alpha(0.55f)
            )
            Spacer(Modifier.height(12.dp))
        }
        Text(title, style = MaterialTheme.typography.titleMedium, color = Palette.InkSoft)
        if (hint != null) {
            Spacer(Modifier.height(4.dp))
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = Palette.InkSoft)
        }
    }
}

/**
 * Message bodies written only in Latin script are laid out left to right, so a
 * sentence-final full stop lands at the end of the line and not at its start.
 * Text that carries Arabic keeps the screen's direction, and mixed text keeps
 * each run its own direction inside the paragraph.
 */
@Composable
fun MessageText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit? = null,
    color: Color = Color.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
) {
    val hasArabic = text.any { c ->
        c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F' ||
            c in '\u08A0'..'\u08FF' || c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF'
    }
    val style = if (fontSize == null) MaterialTheme.typography.bodyLarge
    else MaterialTheme.typography.bodyLarge.copy(fontSize = fontSize)
    val body: @Composable () -> Unit = {
        Text(
            text,
            modifier = modifier.fillMaxWidth(),
            style = style,
            color = color,
            maxLines = maxLines,
            textAlign = TextAlign.Start,
        )
    }
    if (hasArabic) body() else CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { body() }
}

/**
 * A choice field. It reads as one control: the label, the value that is chosen,
 * and a chevron that says it opens a list. Every picker in both apps uses this,
 * so a choice never looks like a plain button next to a separate label.
 */
@Composable
fun PickerField(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Label(label)
        Spacer(Modifier.height(4.dp))
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = RoundedCornerShape(14.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Palette.Green.copy(alpha = 0.55f)),
        ) {
            Text(
                value.ifBlank { placeholder },
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Start,
                color = if (value.isBlank()) Palette.InkSoft else MaterialTheme.colorScheme.onSurface,
            )
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = Palette.InkSoft,
            )
        }
    }
}
