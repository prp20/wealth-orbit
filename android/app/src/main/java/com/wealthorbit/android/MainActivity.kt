package com.wealthorbit.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.wealthorbit.android.ui.explore.ExploreScreen
import com.wealthorbit.android.ui.explore.IndexesScreen
import com.wealthorbit.android.ui.explore.ScreenerScreen
import com.wealthorbit.android.ui.fund.CompareFundsScreen
import com.wealthorbit.android.ui.fund.FundDetailScreen
import com.wealthorbit.android.ui.home.HomeScreen
import com.wealthorbit.android.ui.learn.LearnScreen
import com.wealthorbit.android.ui.portfolio.PortfolioScreen
import com.wealthorbit.android.ui.portfolio.TransactionsScreen
import com.wealthorbit.android.ui.settings.SettingsScreen
import com.wealthorbit.android.ui.setup.SetupScreen
import com.wealthorbit.android.ui.stock.StockDetailScreen
import com.wealthorbit.android.ui.theme.WealthOrbitTheme
import com.wealthorbit.android.ui.watchlist.WatchlistScreen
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
) {
    Home("home", "Home", Icons.Outlined.Home),
    Explore("explore", "Explore", Icons.Outlined.Search),
    Portfolio("portfolio", "Portfolio", Icons.Outlined.AccountBalanceWallet),
    Watchlist("watchlist", "Watchlist", Icons.Outlined.StarOutline),
    Learn("learn", "Learn", Icons.AutoMirrored.Outlined.MenuBook),
}

private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
private fun decode(value: String): String = URLDecoder.decode(value, StandardCharsets.UTF_8.name())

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
        bottomBar = {
            if (showBar) {
                NavigationBar {
                    Dest.entries.forEach { dest ->
                        NavigationBarItem(
                            selected = current?.hierarchy?.any { it.route == dest.route } == true,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.padding(padding),
        ) {
            composable("setup") {
                SetupScreen(
                    onConfigured = {
                        navController.navigate(Dest.Home.route) {
                            popUpTo("setup") { inclusive = true }
                        }
                    },
                )
            }
            composable(Dest.Home.route) {
                HomeScreen(
                    onOpenStock = ::openStock,
                    onOpenFund = ::openFund,
                    onOpenIndexes = { navController.navigate("indexes") },
                    onOpenWatchlist = { navController.navigate(Dest.Watchlist.route) },
                    onOpenSettings = { navController.navigate("settings") },
                )
            }
            composable(Dest.Explore.route) {
                ExploreScreen(
                    onOpenStock = ::openStock,
                    onOpenFund = ::openFund,
                    onOpenScreener = { navController.navigate("screener") },
                    onOpenCompare = { navController.navigate("compare") },
                    onOpenIndexes = { navController.navigate("indexes") },
                )
            }
            composable(Dest.Portfolio.route) {
                PortfolioScreen(
                    onOpenStock = ::openStock,
                    onOpenFund = ::openFund,
                    onOpenTransactions = { navController.navigate("transactions") },
                )
            }
            composable(Dest.Watchlist.route) {
                WatchlistScreen(onOpenStock = ::openStock, onOpenFund = ::openFund)
            }
            composable(Dest.Learn.route) { LearnScreen() }
            composable(
                route = "stock/{symbol}",
                arguments = listOf(navArgument("symbol") { type = NavType.StringType }),
            ) { entry ->
                StockDetailScreen(
                    symbol = decode(entry.arguments?.getString("symbol").orEmpty()),
                    onBack = { navController.popBackStack() },
                    onOpenStock = ::openStock,
                )
            }
            composable(
                route = "fund/{code}",
                arguments = listOf(navArgument("code") { type = NavType.StringType }),
            ) { entry ->
                FundDetailScreen(
                    schemeCode = decode(entry.arguments?.getString("code").orEmpty()),
                    onBack = { navController.popBackStack() },
                    onCompare = { code -> navController.navigate("compare/${encode(code)}") },
                )
            }
            composable("screener") {
                ScreenerScreen(onBack = { navController.popBackStack() }, onOpenStock = ::openStock)
            }
            composable("indexes") { IndexesScreen(onBack = { navController.popBackStack() }) }
            composable("transactions") { TransactionsScreen(onBack = { navController.popBackStack() }) }
            composable("compare") {
                CompareFundsScreen(initialLeft = null, onBack = { navController.popBackStack() })
            }
            composable(
                route = "compare/{code}",
                arguments = listOf(navArgument("code") { type = NavType.StringType }),
            ) { entry ->
                CompareFundsScreen(
                    initialLeft = decode(entry.arguments?.getString("code").orEmpty()),
                    onBack = { navController.popBackStack() },
                )
            }
            composable("settings") {
                SettingsScreen(
                    onOpenSetup = { navController.navigate("setup") },
                    onThemeChanged = onThemeChanged,
                )
            }
        }
    }
}
