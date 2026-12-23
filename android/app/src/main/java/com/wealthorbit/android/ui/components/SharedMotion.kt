package com.wealthorbit.android.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

val LocalNavAnimatedScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

fun stockSharedKey(symbol: String): String = "stock-symbol-${symbol.trim().uppercase()}"

/** Moves a quote symbol into the stock-detail header when both ends are on screen. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedStockSymbol(symbol: String?): Modifier {
    if (symbol.isNullOrBlank()) return this
    val shared = LocalSharedTransitionScope.current ?: return this
    val animated = LocalNavAnimatedScope.current ?: return this
    return with(shared) {
        sharedElement(
            state = rememberSharedContentState(key = stockSharedKey(symbol)),
            animatedVisibilityScope = animated,
        )
    }
}
