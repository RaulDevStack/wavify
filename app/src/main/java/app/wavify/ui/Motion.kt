package app.wavify.ui

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

/**
 * Movimiento al estilo de los gestores de ventanas tipo Hyprland: todo se mueve con muelles
 * (rápidos al empezar, se asientan suaves, con un pelín de rebote) y se puede interrumpir a
 * mitad. Con «Animaciones fluidas» desactivado, transiciones cortas y sin rebote.
 */
val LocalFluid = compositionLocalOf { true }

/** Vibración corta (si el ajuste lo permite) */
val LocalTick = compositionLocalOf<() -> Unit> { {} }

object Motion {
    /** Pantallas, hojas, desplazamientos grandes */
    fun <T> screen(fluid: Boolean): FiniteAnimationSpec<T> =
        if (fluid) spring(dampingRatio = 0.86f, stiffness = 340f) else tween(160)

    /** Elementos pequeños: indicadores, iconos, botones (más vivo, con rebote) */
    fun <T> bouncy(fluid: Boolean): FiniteAnimationSpec<T> =
        if (fluid) spring(dampingRatio = 0.62f, stiffness = 520f) else tween(120)

    /** Desvanecidos */
    fun <T> fade(fluid: Boolean): FiniteAnimationSpec<T> =
        if (fluid) spring(stiffness = Spring.StiffnessMediumLow) else tween(120)
}

@Composable
fun <T> screenSpec(): FiniteAnimationSpec<T> = Motion.screen(LocalFluid.current)

@Composable
fun <T> bouncySpec(): FiniteAnimationSpec<T> = Motion.bouncy(LocalFluid.current)

@Composable
fun <T> fadeSpec(): FiniteAnimationSpec<T> = Motion.fade(LocalFluid.current)

@Composable
fun rememberTick(enabled: Boolean): () -> Unit {
    val haptic = LocalHapticFeedback.current
    return remember(enabled, haptic) { { if (enabled) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick) } }
}

/** Clic que «se hunde» un poco al pulsar y rebota al soltar */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressable(
    enabled: Boolean = true,
    pressedScale: Float = 0.95f,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fluid = LocalFluid.current
    val tick = LocalTick.current
    val scale by animateFloatAsState(
        if (pressed && fluid) pressedScale else 1f,
        spring<Float>(dampingRatio = 0.5f, stiffness = 700f),
        label = "press",
    )
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .combinedClickable(
            interactionSource = source,
            indication = LocalIndication.current,
            enabled = enabled,
            onLongClick = onLongClick?.let { { tick(); it() } },
            onClick = onClick,
        )
}
