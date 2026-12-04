package app.vitalwatch.two.core.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class DockItem(val key: String, val label: String, val icon: ImageVector, val badge: Int = 0)

/**
 * Dock em pilula flutuando sobre o conteudo. So o item ativo mostra o rotulo, e o
 * fundo salvia desliza ate ele.
 */
@Composable
fun FloatingDock(items: List<DockItem>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val p = Soft.colors
    val density = LocalDensity.current
    // Posicao e largura de cada item, medidas depois do layout.
    val bounds = remember { mutableStateMapOf<String, Pair<Dp, Dp>>() }
    val target = bounds[selected]
    val springy = spring<Dp>(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)
    val x by animateDpAsState(target?.first ?: 0.dp, springy, label = "x")
    val w by animateDpAsState(target?.second ?: 0.dp, springy, label = "w")

    Box(
        modifier
            .softShadow(Soft.pill, 18.dp, p.shadow)
            .clip(Soft.pill)
            .background(p.surface.copy(alpha = 0.94f))
            .padding(6.dp),
    ) {
        if (target != null) {
            Box(Modifier.offset(x = x).width(w).height(52.dp).clip(Soft.pill).background(p.sageWash))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            items.forEach { item ->
                val active = item.key == selected
                Row(
                    Modifier
                        .onPlaced { c ->
                            with(density) { bounds[item.key] = c.positionInParent().x.toDp() to c.size.width.toDp() }
                        }
                        .height(52.dp)
                        .clip(Soft.pill)
                        .clickable(remember { MutableInteractionSource() }, null) { onSelect(item.key) }
                        .semantics {
                            role = Role.Tab
                            this.selected = active
                            contentDescription = if (item.badge > 0) "${item.label}, ${item.badge} novos" else item.label
                        }
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        Icon(item.icon, null, tint = if (active) p.sage else p.muted, modifier = Modifier.size(26.dp))
                        if (item.badge > 0) Badge(item.badge, Modifier.align(Alignment.TopEnd).offset(x = 9.dp, y = (-7).dp))
                    }
                    AnimatedVisibility(
                        visible = active,
                        enter = expandHorizontally(tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(220)),
                        exit = shrinkHorizontally(tween(200, easing = FastOutSlowInEasing)) + fadeOut(tween(120)),
                    ) {
                        Row {
                            Spacer(Modifier.width(10.dp))
                            Text(item.label, style = MaterialTheme.typography.labelLarge, color = p.sage, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Badge(count: Int, modifier: Modifier = Modifier) {
    val p = Soft.colors
    Box(
        modifier
            .size(if (count > 9) 22.dp else 19.dp)
            .clip(CircleShape)
            .background(p.surface)
            .padding(2.dp)
            .clip(CircleShape)
            .background(p.emergency.ink),
        contentAlignment = Alignment.Center,
    ) {
        Text(if (count > 9) "9+" else "$count", color = p.emergency.onInk, fontSize = 10.sp, fontFamily = Nunito, style = MaterialTheme.typography.labelSmall)
    }
}
