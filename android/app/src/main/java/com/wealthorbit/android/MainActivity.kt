package com.wealthorbit.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.wealthorbit.android.data.ThemeMode
import com.wealthorbit.android.data.ThemeStore
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.ui.components.LocalNavAnimatedScope
import com.wealthorbit.android.ui.components.LocalSharedTransitionScope
import com.wealthorbit.android.ui.explore.ExploreScreen
import com.wealthorbit.android.ui.explore.IndexesScreen
import com.wealthorbit.android.ui.explore.ScreenerScreen
import com.wealthorbit.android.ui.fund.CompareFundsScreen
import com.wealthorbit.android.ui.fund.FundDetailScreen
import com.wealthorbit.android.ui.home.HomeScreen
import com.wealthorbit.android.ui.learn.LearnScreen
import com.wealthorbit.android.ui.portfolio.PortfolioScreen
import com.wealthorbit.android.ui.portfolio.TradeScreen
import com.wealthorbit.android.ui.portfolio.TransactionsScreen
import com.wealthorbit.android.ui.spend.SpendTrackerScreen
import com.wealthorbit.android.ui.settings.SettingsScreen
import com.wealthorbit.android.ui.setup.SetupScreen
import com.wealthorbit.android.ui.stock.StockDetailScreen
import com.wealthorbit.android.ui.theme.OrbitMotion
import com.wealthorbit.android.ui.theme.WealthOrbitTheme
import com.wealthorbit.android.ui.watchlist.WatchlistScreen
import com.wealthorbit.android.ui.theme.LocalOrbitColors
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val start = if (PoolerConfigStore(this).isConfigured()) Dest.Home.route else "setup"
        setContent {
            val themeStore = remember { ThemeStore(this) }
            var themeMode by remember { mutableStateOf(themeStore.load()) }
            val dark = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            WealthOrbitTheme(darkTheme = dark) {
                val bar = MaterialTheme.colorScheme.background.toArgb()
                SideEffect {
                    val style = if (dark) SystemBarStyle.dark(bar) else SystemBarStyle.light(bar, bar)
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                WealthOrbitApp(
                    startDestination = start,
                    onThemeChanged = { themeMode = it },
                )
            }
        }
    }
}

private enum class Dest(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    Home("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    Explore("explore", "Explore", Icons.Outlined.Search, Icons.Filled.Search),
    Portfolio("portfolio", "Portfolio", Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet),
    Spend("spend", "Spend", Icons.Outlined.Payments, Icons.Filled.Payments),
    Watchlist("watchlist", "Watch", Icons.Outlined.StarOutline, Icons.Filled.Star),
    Learn("learn", "Learn", Icons.AutoMirrored.Outlined.MenuBook, Icons.AutoMirrored.Filled.MenuBook),
}

private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
private fun decode(value: String): String = URLDecoder.decode(value, StandardCharsets.UTF_8.name())

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun WealthOrbitApp(
    startDestination: String = "setup",
    onThemeChanged: (ThemeMode) -> Unit = {},
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination
    val showBar = Dest.entries.any { dest ->
        current?.hierarchy?.any { it.route == dest.route } == true
    }

    fun openStock(symbol: String) = navController.navigate("stock/${encode(symbol)}")
    fun openFund(code: String) = navController.navigate("fund/${encode(code)}")

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBar) {
                NavigationBar(
                    containerColor = LocalOrbitColors.current.groupedSurface,
                    tonalElevation = 0.dp,
                ) {
                    Dest.entries.forEach { dest ->
                        val selected = current?.hierarchy?.any { it.route == dest.route } == true
                        val iconScale by animateFloatAsState(
                            targetValue = if (selected) 1.08f else 1f,
                            animationSpec = OrbitMotion.spatial(),
                            label = "tab-icon",
                        )
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    if (selected) dest.selectedIcon else dest.icon,
                                    contentDescription = dest.label,
                                    modifier = Modifier.graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                                )
                            },
                            label = {
                                Text(
                                    dest.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        SharedTransitionLayout(Modifier.padding(padding)) {
            CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                NavHost(
                    navController = navController,
                    startDestination = startDestination,
                    modifier = Modifier.fillMaxSize(),
                    enterTransition = {
                        fadeIn(OrbitMotion.effects()) + slideInHorizontally(OrbitMotion.spatial()) { it / 8 }
                    },
                    exitTransition = {
                        fadeOut(OrbitMotion.effects()) + slideOutHorizontally(OrbitMotion.spatial()) { -it / 10 }
                    },
                    popEnterTransition = {
                        fadeIn(OrbitMotion.effects()) + slideInHorizontally(OrbitMotion.spatial()) { -it / 8 }
                    },
                    popExitTransition = {
                        fadeOut(OrbitMotion.effects()) + slideOutHorizontally(OrbitMotion.spatial()) { it / 10 }
                    },
                ) {
                    composable("setup") {
                        SharedScreen(this) {
                            SetupScreen(
                                onConfigured = {
                                    navController.navigate(Dest.Home.route) {
                                        popUpTo("setup") { inclusive = true }
                                    }
                                },
                            )
                        }
                    }
                    composable(Dest.Home.route) {
                        SharedScreen(this) {
                            HomeScreen(
                                onOpenStock = ::openStock,
                                onOpenFund = ::openFund,
                                onOpenIndexes = { navController.navigate("indexes") },
                                onOpenSettings = { navController.navigate("settings") },
                            )
                        }
                    }
                    composable(Dest.Explore.route) {
                        SharedScreen(this) {
                            ExploreScreen(
                                onOpenStock = ::openStock,
                                onOpenFund = ::openFund,
                                onOpenScreener = { navController.navigate("screener") },
                                onOpenCompare = { navController.navigate("compare") },
                                onOpenIndexes = { navController.navigate("indexes") },
                            )
                        }
                    }
                    composable(Dest.Portfolio.route) {
                        SharedScreen(this) {
                            PortfolioScreen(
                                onOpenStock = ::openStock,
                                onOpenFund = ::openFund,
                                onOpenTransactions = { navController.navigate("transactions") },
                                onAddTrade = { navController.navigate("trade") },
                            )
                        }
                    }
                    composable(Dest.Spend.route) {
                        SharedScreen(this) { SpendTrackerScreen() }
                    }
                    composable(Dest.Watchlist.route) {
                        SharedScreen(this) {
                            WatchlistScreen(onOpenStock = ::openStock, onOpenFund = ::openFund)
                        }
                    }
                    composable(Dest.Learn.route) {
                        SharedScreen(this) { LearnScreen() }
                    }
                    composable(
                        route = "stock/{symbol}",
                        arguments = listOf(navArgument("symbol") { type = NavType.StringType }),
                        enterTransition = { fadeIn(OrbitMotion.effects()) + scaleIn(OrbitMotion.spatial(), initialScale = 0.96f) },
                        exitTransition = { fadeOut(OrbitMotion.effects()) },
                        popEnterTransition = { fadeIn(OrbitMotion.effects()) },
                        popExitTransition = { fadeOut(OrbitMotion.effects()) + scaleOut(OrbitMotion.spatial(), targetScale = 0.96f) },
                    ) { entry ->
                        SharedScreen(this) {
                            StockDetailScreen(
                                symbol = decode(entry.arguments?.getString("symbol").orEmpty()),
                                onBack = { navController.popBackStack() },
                                onOpenStock = ::openStock,
                            )
                        }
                    }
                    composable(
                        route = "fund/{code}",
                        arguments = listOf(navArgument("code") { type = NavType.StringType }),
                    ) { entry ->
                        SharedScreen(this) {
                            FundDetailScreen(
                                schemeCode = decode(entry.arguments?.getString("code").orEmpty()),
                                onBack = { navController.popBackStack() },
                                onCompare = { code -> navController.navigate("compare/${encode(code)}") },
                            )
                        }
                    }
                    composable("screener") {
                        SharedScreen(this) {
                            ScreenerScreen(onBack = { navController.popBackStack() }, onOpenStock = ::openStock)
                        }
                    }
                    composable("indexes") {
                        SharedScreen(this) { IndexesScreen(onBack = { navController.popBackStack() }) }
                    }
                    composable("transactions") {
                        SharedScreen(this) {
                            TransactionsScreen(
                                onBack = { navController.popBackStack() },
                                onEditTrade = { id -> navController.navigate("trade/${encode(id)}") },
                            )
                        }
                    }
                    composable("trade") {
                        SharedScreen(this) { TradeScreen(onBack = { navController.popBackStack() }) }
                    }
                    composable(
                        route = "trade/{id}",
                        arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    ) { entry ->
                        SharedScreen(this) {
                            TradeScreen(
                                onBack = { navController.popBackStack() },
                                existingId = decode(entry.arguments?.getString("id").orEmpty()),
                            )
                        }
                    }
                    composable("compare") {
                        SharedScreen(this) {
                            CompareFundsScreen(initialLeft = null, onBack = { navController.popBackStack() })
                        }
                    }
                    composable(
                        route = "compare/{code}",
                        arguments = listOf(navArgument("code") { type = NavType.StringType }),
                    ) { entry ->
                        SharedScreen(this) {
                            CompareFundsScreen(
                                initialLeft = decode(entry.arguments?.getString("code").orEmpty()),
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                    composable("settings") {
                        SharedScreen(this) {
                            SettingsScreen(
                                onOpenSetup = { navController.navigate("setup") },
                                onThemeChanged = onThemeChanged,
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedScreen(scope: AnimatedContentScope, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalNavAnimatedScope provides scope, content = content)
}
