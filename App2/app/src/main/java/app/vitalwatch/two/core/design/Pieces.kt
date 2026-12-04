package app.vitalwatch.two.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Mensagem curta que aparece por cima de tudo ("Pronto, atendido"). */
val LocalFlash = compositionLocalOf<(String) -> Unit> { {} }

/** Sombra difusa e quente, no lugar de bordas. */
fun Modifier.softShadow(shape: androidx.compose.ui.graphics.Shape = Soft.card, elevation: Dp = 10.dp, color: Color = Color(0xFF6B5A45)) =
    this.shadow(elevation, shape, clip = false, ambientColor = color.copy(alpha = 0.10f), spotColor = color.copy(alpha = 0.16f))

@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    color: Color = Soft.colors.surface,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = Soft.colors
    Column(
        modifier
            .fillMaxWidth()
            .softShadow(color = p.shadow, elevation = if (p.dark) 0.dp else 10.dp)
            .clip(Soft.card)
            .background(color)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

/** Circulo com a inicial, na cor do estado. */
@Composable
fun Initial(letter: String, tone: Tone, size: Dp = 56.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(tone.wash),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, color = tone.ink, fontFamily = Nunito, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.42f).sp)
    }
}

/** Pontinho de estado; na emergencia ele respira. */
@Composable
fun MoodDot(tone: Tone, breathing: Boolean = false, size: Dp = 10.dp) {
    val pulse = if (breathing) {
        val t = rememberInfiniteTransition(label = "dot")
        t.animateFloat(0.35f, 1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a").value
    } else 1f
    Box(Modifier.size(size * 2), contentAlignment = Alignment.Center) {
        if (breathing) Box(Modifier.size(size * 2).clip(CircleShape).background(tone.ink.copy(alpha = 0.25f * pulse)))
        Box(Modifier.size(size).clip(CircleShape).background(tone.ink))
    }
}

@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
    icon: ImageVector? = null,
) {
    val p = Soft.colors
    val ink = tone?.ink ?: p.sage
    val on = tone?.onInk ?: if (p.dark) p.fine.onInk else Color.White
    val bg by animateColorAsState(if (enabled) ink else p.faint, label = "bg")
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(Soft.button)
            .background(bg)
            .clickable(enabled = enabled && !busy, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(22.dp), color = on, strokeWidth = 2.5.dp)
        } else {
            if (icon != null) {
                Icon(icon, null, tint = if (enabled) on else p.muted, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) on else p.muted)
        }
    }
}

/** Botao secundario: fundo suave, sem contorno. */
@Composable
fun GentleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Tone? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val p = Soft.colors
    val wash = tone?.wash ?: p.sageWash
    val ink = tone?.ink ?: p.sage
    Row(
        modifier
            .heightIn(min = 52.dp)
            .clip(Soft.button)
            .background(wash)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = ink, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = if (enabled) ink else p.muted)
    }
}

@Composable
fun TextAction(text: String, onClick: () -> Unit, color: Color = Soft.colors.sage, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        modifier = modifier.clip(Soft.pill).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

/** Botao redondo de icone, sobre fundo suave. */
@Composable
fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = Soft.colors.text, wash: Color = Soft.colors.surface) {
    Box(
        Modifier.size(48.dp).softShadow(CircleShape, 6.dp, Soft.colors.shadow).clip(CircleShape).background(wash).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = tint, modifier = Modifier.size(24.dp)) }
}

@Composable
fun BackRow(title: String? = null, onBack: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.Filled.ArrowBack, "Voltar", onBack)
        if (title != null) {
            Spacer(Modifier.width(14.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, color = Soft.colors.text, modifier = Modifier.weight(1f))
        } else Spacer(Modifier.weight(1f))
        trailing()
    }
}

/** Etiqueta macia: "em pé", "87%". */
@Composable
fun Chip(text: String, tone: Tone? = null, icon: (@Composable () -> Unit)? = null) {
    val p = Soft.colors
    Row(
        Modifier.clip(Soft.pill).background(tone?.wash ?: p.faint).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            icon()
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = tone?.ink ?: p.text)
    }
}

/** Controle segmentado em pilula, com o fundo deslizando ate a opcao escolhida. */
@Composable
fun PillSegments(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = Soft.colors
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier.fillMaxWidth().clip(Soft.pill).background(p.faint).padding(4.dp),
    ) {
        val w = maxWidth / options.size
        val x by animateDpAsState(w * selected, tween(240, easing = FastOutSlowInEasing), label = "seg")
        Box(
            Modifier.offset(x = x).width(w).height(44.dp)
                .softShadow(Soft.pill, 4.dp, p.shadow).clip(Soft.pill).background(p.surface),
        )
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                Box(
                    Modifier.weight(1f).height(44.dp).clip(Soft.pill)
                        .clickable(remember { MutableInteractionSource() }, null) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (i == selected) p.text else p.muted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun SoftField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    hint: String? = null,
    error: String? = null,
    singleLine: Boolean = true,
) {
    val p = Soft.colors
    Column(modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = p.muted, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp),
            singleLine = singleLine,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = p.text),
            placeholder = hint?.let { { Text(it, style = MaterialTheme.typography.bodyLarge, color = p.muted.copy(alpha = 0.7f)) } },
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboard),
            isError = error != null,
            shape = Soft.field,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = p.surface,
                unfocusedContainerColor = p.surface,
                focusedBorderColor = p.sage,
                unfocusedBorderColor = Color.Transparent,
                errorBorderColor = p.emergency.ink,
                cursorColor = p.sage,
            ),
        )
        if (error != null) {
            Text(error, style = MaterialTheme.typography.bodySmall, color = p.emergency.ink, modifier = Modifier.padding(start = 6.dp, top = 4.dp))
        }
    }
}

@Composable
fun ScreenTitle(title: String, subtitle: String? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    val p = Soft.colors
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = p.muted)
            Text(title, style = MaterialTheme.typography.headlineLarge, color = p.text)
        }
        trailing()
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = Soft.colors.muted,
        modifier = modifier.padding(start = 6.dp, top = 18.dp, bottom = 10.dp),
    )
}

/** Estado vazio: um desenho calmo, uma frase e talvez uma acao. */
@Composable
fun Calm(title: String, body: String, tone: Tone = Soft.colors.fine, action: (@Composable () -> Unit)? = null) {
    val p = Soft.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(120.dp)) {
            drawCircle(tone.wash, radius = size.minDimension / 2)
            drawCircle(tone.ink.copy(alpha = 0.18f), radius = size.minDimension / 3.2f, center = Offset(size.width * 0.62f, size.height * 0.4f))
            drawArc(
                tone.ink, startAngle = 20f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(size.width * 0.3f, size.height * 0.34f), size = Size(size.width * 0.4f, size.height * 0.34f),
                style = Stroke(width = 7.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = p.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

/** Faixa de erro macia, com "Tentar de novo". */
@Composable
fun Oops(message: String, onRetry: (() -> Unit)? = null) {
    val p = Soft.colors
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(Soft.button).background(p.attention.wash).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = p.text, modifier = Modifier.weight(1f))
        if (onRetry != null) TextAction("Tentar de novo", onRetry, color = p.attention.ink)
    }
}

/** Bateria desenhada, para nao depender de pacote grande de icones. */
@Composable
fun BatteryGlyph(pct: Double?, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(width = 20.dp, height = 11.dp)) {
        val stroke = 1.6.dp.toPx()
        val body = Size(size.width - 3.dp.toPx(), size.height)
        drawRoundRect(tint, size = body, cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(stroke))
        drawRoundRect(tint, topLeft = Offset(body.width + 0.6.dp.toPx(), size.height * 0.3f), size = Size(2.dp.toPx(), size.height * 0.4f), cornerRadius = CornerRadius(1.dp.toPx()))
        val level = ((pct ?: 0.0) / 100.0).coerceIn(0.0, 1.0).toFloat()
        val inset = stroke * 1.6f
        drawRoundRect(
            tint, topLeft = Offset(inset, inset),
            size = Size((body.width - inset * 2) * level, body.height - inset * 2), cornerRadius = CornerRadius(1.5.dp.toPx()),
        )
    }
}

/** Halo vermelho que respira por tras de um cartao em emergencia. */
fun Modifier.breathingHalo(color: Color, phase: Float, radius: Dp = 28.dp) = this.drawBehind {
    val grow = 6.dp.toPx() + 8.dp.toPx() * phase
    drawRoundRect(
        color.copy(alpha = 0.10f + 0.16f * (1f - phase)),
        topLeft = Offset(-grow, -grow),
        size = Size(size.width + grow * 2, size.height + grow * 2),
        cornerRadius = CornerRadius(radius.toPx() + grow),
    )
}

@Composable
fun rememberBreath(): Float {
    val t = rememberInfiniteTransition(label = "halo")
    return t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p").value
}

@Composable
fun Busy(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Soft.colors.sage, strokeWidth = 3.dp)
    }
}

val RoundedTop = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
