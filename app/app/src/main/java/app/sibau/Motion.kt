package app.sibau

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay

// How Sibau moves. Everything here stands still when "Remove animations" is on in Android's settings.

/** Slides one page over to the next. [way] is 1 to go deeper or right, -1 to come back. */
fun slide(way: Int, share: Int = 4): ContentTransform =
    (slideInHorizontally(tween(380, easing = SMOOTH)) { it / share * way } + fadeIn(tween(200))) togetherWith
        (slideOutHorizontally(tween(380, easing = SMOOTH)) { -it / share * way } + fadeOut(tween(220)))

/** Shows the page for [target] and slides between pages. [depth] tells which way: higher numbers come in from the right. */
@Composable
fun <T : Any> Pages(target: T, depth: (T) -> Int, modifier: Modifier = Modifier, page: @Composable (T) -> Unit) {
    val saved = rememberSaveableStateHolder()   // pages you come back to keep their place
    AnimatedContent(target, modifier, label = "page", transitionSpec = {
        slide(if (depth(targetState) >= depth(initialState)) 1 else -1)
    }) { t -> Box(Modifier.fillMaxSize()) { saved.SaveableStateProvider(t) { page(t) } } }
}

/** Rises into place, each item a little after the one before. Only the first time its page is shown. */
fun Modifier.rise(index: Int, play: Boolean = true): Modifier = composed {
    val t = remember { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(Unit) { if (t.value < 1f) { delay(index.coerceAtMost(8) * 45L); t.animateTo(1f, tween(420, easing = SMOOTH)) } }
    graphicsLayer { alpha = t.value; translationY = (1 - t.value) * 22 * density }
}

/** True until a page's first items have risen, also after coming back to it. */
@Composable
fun rememberFirstShow(): Boolean {
    var first by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(700); first = false }
    return first
}

/** Grows in with a small bounce. */
fun Modifier.pop(wait: Int = 0): Modifier = composed {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(480, wait, SPRINGY)) }
    graphicsLayer { val s = 0.7f + 0.3f * t.value; scaleX = s; scaleY = s; alpha = (t.value * 2).coerceIn(0f, 1f) }
}

/** Slow, small breathing, for a picture on a page that waits. */
fun Modifier.breathe(): Modifier = composed {
    val t by rememberInfiniteTransition(label = "breathe").animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    graphicsLayer { val s = 1f + 0.035f * t; scaleX = s; scaleY = s; translationY = -3 * density * t }
}
