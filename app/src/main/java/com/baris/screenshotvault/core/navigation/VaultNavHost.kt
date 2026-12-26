package com.baris.screenshotvault.core.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.baris.screenshotvault.R
import com.baris.screenshotvault.feature.detail.DetailRoute
import com.baris.screenshotvault.feature.favorites.FavoritesRoute
import com.baris.screenshotvault.feature.gallery.GalleryRoute
import com.baris.screenshotvault.feature.home.HomeRoute
import com.baris.screenshotvault.feature.search.SearchRoute

enum class TopDestination(val route: String, @StringRes val label: Int, @DrawableRes val icon: Int) {
    Home("home", R.string.nav_home, R.drawable.ic_home),
    Gallery("gallery", R.string.nav_gallery, R.drawable.ic_gallery),
    Search("search", R.string.nav_search, R.drawable.ic_search),
    Favorites("favorites", R.string.nav_favorites, R.drawable.ic_favorite),
}

private fun NavHostController.openTopLevel(destination: TopDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

private const val DETAIL_ROUTE = "detail/{id}"

@Composable
fun VaultNavHost() {
    val navController = rememberNavController()
    val entry by navController.currentBackStackEntryAsState()

    Scaffold(
        bottomBar = {
            if (entry?.destination?.route != DETAIL_ROUTE) NavigationBar {
                TopDestination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = entry?.destination?.route == destination.route,
                        onClick = { navController.openTopLevel(destination) },
                        icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                        label = { Text(stringResource(destination.label)) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(navController, startDestination = TopDestination.Home.route, modifier = Modifier.padding(padding)) {
            composable(TopDestination.Home.route) {
                HomeRoute(onSearch = { navController.openTopLevel(TopDestination.Search) })
            }
            composable(TopDestination.Gallery.route) {
                GalleryRoute(onOpen = { navController.navigate("detail/$it") { launchSingleTop = true } })
            }
            composable(TopDestination.Search.route) {
                SearchRoute(onOpen = { navController.navigate("detail/$it") { launchSingleTop = true } })
            }
            composable(TopDestination.Favorites.route) {
                FavoritesRoute(onOpen = { navController.navigate("detail/$it") { launchSingleTop = true } })
            }
            composable(DETAIL_ROUTE, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                DetailRoute(onBack = { navController.popBackStack(DETAIL_ROUTE, inclusive = true) })
            }
        }
    }
}
