package it.mereu.tempofamiglia.ui.components

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import it.mereu.tempofamiglia.domain.TransitionDirection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

const val PAGE_TRANSITION_DURATION_MS = 300
private const val PREDICTIVE_BACK_MAX_SHIFT_FRACTION = 0.18f

/** Curva M3 emphasized decelerate per transizioni fluide di ingresso/uscita. */
val EmphasizedDecelerateEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

/**
 * Transizione push/pop stile iOS con parallasse ~1/4 sulla pagina sottostante:
 * - PUSH: la nuova pagina entra scorrendo da destra (+fade leggero), quella sotto arretra di 1/4 verso sinistra.
 * - POP: la pagina corrente scorre via verso destra, scoprendo la pagina precedente che rientra da sinistra (-1/4 -> 0).
 */
fun pushPopContentTransform(
    direction: TransitionDirection,
    targetZIndex: Float
): ContentTransform {
    return when (direction) {
        TransitionDirection.PUSH -> {
            val enter = slideInHorizontally(
                animationSpec = tween(
                    durationMillis = PAGE_TRANSITION_DURATION_MS,
                    easing = EmphasizedDecelerateEasing
                ),
                initialOffsetX = { fullWidth -> fullWidth }
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = 160,
                    easing = LinearOutSlowInEasing
                ),
                initialAlpha = 0.94f
            )
            val exit = slideOutHorizontally(
                animationSpec = tween(
                    durationMillis = PAGE_TRANSITION_DURATION_MS,
                    easing = EmphasizedDecelerateEasing
                ),
                targetOffsetX = { fullWidth -> -(fullWidth / 4) }
            ) + fadeOut(
                animationSpec = tween(
                    durationMillis = PAGE_TRANSITION_DURATION_MS,
                    easing = EmphasizedDecelerateEasing
                ),
                targetAlpha = 0.86f
            )
            ContentTransform(
                targetContentEnter = enter,
                initialContentExit = exit,
                targetContentZIndex = targetZIndex,
                sizeTransform = SizeTransform(clip = true)
            )
        }

        TransitionDirection.POP -> {
            val enter = slideInHorizontally(
                animationSpec = tween(
                    durationMillis = PAGE_TRANSITION_DURATION_MS,
                    easing = EmphasizedDecelerateEasing
                ),
                initialOffsetX = { fullWidth -> -(fullWidth / 4) }
            ) + fadeIn(
                animationSpec = tween(
                    durationMillis = 260,
                    easing = EmphasizedDecelerateEasing
                ),
                initialAlpha = 0.86f
            )
            val exit = slideOutHorizontally(
                animationSpec = tween(
                    durationMillis = PAGE_TRANSITION_DURATION_MS,
                    easing = EmphasizedDecelerateEasing
                ),
                targetOffsetX = { fullWidth -> fullWidth }
            ) + fadeOut(
                animationSpec = tween(
                    durationMillis = 260,
                    easing = EmphasizedDecelerateEasing
                ),
                targetAlpha = 0.96f
            )
            ContentTransform(
                targetContentEnter = enter,
                initialContentExit = exit,
                targetContentZIndex = targetZIndex,
                sizeTransform = SizeTransform(clip = true)
            )
        }

        TransitionDirection.NONE -> {
            ContentTransform(
                targetContentEnter = EnterTransition.None,
                initialContentExit = ExitTransition.None,
                targetContentZIndex = targetZIndex,
                sizeTransform = SizeTransform(clip = true)
            )
        }
    }
}

/**
 * Gestisce il progresso live del gesto Android 14–16 Predictive Back.
 * Quando il gesto viene confermato, l'offset iniziale viene conservato per la route in uscita
 * così lo slide-out verso destra prosegue senza scatti indietro.
 */
@Stable
class PredictiveBackState internal constructor(
    private val scope: CoroutineScope
) {
    val backProgress = Animatable(0f)
    private val committedExitOffsets = mutableStateMapOf<Any, Float>()

    fun offsetFractionFor(routeKey: Any, isActiveRoute: Boolean): Float {
        return if (isActiveRoute) {
            backProgress.value * PREDICTIVE_BACK_MAX_SHIFT_FRACTION
        } else {
            committedExitOffsets[routeKey] ?: 0f
        }
    }

    internal suspend fun updateProgress(progress: Float) {
        backProgress.snapTo(progress.coerceIn(0f, 1f))
    }

    internal fun commit(leavingKey: Any) {
        val currentShift = backProgress.value * PREDICTIVE_BACK_MAX_SHIFT_FRACTION
        if (currentShift > 0f) {
            committedExitOffsets[leavingKey] = currentShift
        } else {
            committedExitOffsets.remove(leavingKey)
        }
        scope.launch {
            backProgress.snapTo(0f)
        }
    }

    internal fun clearExitOffset(routeKey: Any) {
        committedExitOffsets.remove(routeKey)
    }

    internal fun cancel() {
        scope.launch {
            backProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = 180,
                    easing = EmphasizedDecelerateEasing
                )
            )
        }
    }
}

@Composable
fun rememberPredictiveBackState(): PredictiveBackState {
    val scope = rememberCoroutineScope()
    return remember(scope) { PredictiveBackState(scope) }
}

/**
 * Registra un [PredictiveBackHandler] compatibile con gesture predictive back (Android 14–16)
 * e con navigazione a 3 pulsanti / Android < 14 (dove il flow termina subito a 0f).
 */
@Composable
fun PredictiveBackEffect(
    enabled: Boolean,
    currentRouteKey: Any,
    state: PredictiveBackState,
    onBackCommitted: () -> Unit
) {
    PredictiveBackHandler(enabled = enabled) { progress ->
        var lastProgress = 0f
        try {
            progress.collect { event ->
                lastProgress = event.progress
                state.updateProgress(event.progress)
            }
            if (lastProgress > 0f) {
                state.commit(currentRouteKey)
            } else {
                state.clearExitOffset(currentRouteKey)
            }
            onBackCommitted()
        } catch (_: CancellationException) {
            state.cancel()
        }
    }
}

fun Modifier.predictiveBackOffset(
    state: PredictiveBackState,
    routeKey: Any,
    isActiveRoute: Boolean
): Modifier = this.graphicsLayer {
    val fraction = state.offsetFractionFor(routeKey, isActiveRoute)
    translationX = size.width * fraction
}
