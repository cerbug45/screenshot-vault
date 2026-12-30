package com.baris.screenshotvault.core.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.saveable.rememberSaveable
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import com.baris.screenshotvault.feature.settings.BackupScreen
import com.baris.screenshotvault.feature.gallery.rememberImagePicker
import com.baris.screenshotvault.data.importing.ImportManager
import javax.inject.Inject
import dagger.hilt.android.lifecycle.HiltViewModel
import androidx.lifecycle.ViewModel
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.material3.Surface
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import com.baris.screenshotvault.feature.statistics.StatisticsRoute
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.LaunchedEffect
import com.baris.screenshotvault.feature.reminder.RemindersRoute
import com.baris.screenshotvault.feature.collections.Tool
import com.baris.screenshotvault.feature.finance.FinanceRoute
import com.baris.screenshotvault.feature.product.ProductRoute
import com.baris.screenshotvault.feature.product.ProductsRoute
import com.baris.screenshotvault.feature.trip.TripRoute
import com.baris.screenshotvault.feature.trip.TripsRoute
import com.baris.screenshotvault.feature.vault.SensitiveRoute
import com.baris.screenshotvault.feature.vault.VaultRoute
import com.baris.screenshotvault.feature.assistant.AssistantRoute
import com.baris.screenshotvault.feature.storage.CleanupRoute
import com.baris.screenshotvault.feature.storage.CompareRoute
import com.baris.screenshotvault.feature.storage.SortRoute
import com.baris.screenshotvault.feature.storage.StorageRoute
import com.baris.screenshotvault.feature.relation.RelationsRoute
import com.baris.screenshotvault.feature.smart.SmartAlbumRoute
import com.baris.screenshotvault.feature.smart.SmartAlbumsRoute
import com.baris.screenshotvault.feature.tags.TagRoute
import com.baris.screenshotvault.feature.tags.TagsRoute
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.settings.AppPrefs
import com.baris.screenshotvault.feature.albums.AlbumImportRoute
import com.baris.screenshotvault.feature.category.CategoryRoute
import com.baris.screenshotvault.feature.collections.CollectionsRoute
import com.baris.screenshotvault.feature.collections.ToolsScreen
import com.baris.screenshotvault.feature.detail.DetailRoute
import com.baris.screenshotvault.feature.favorites.FavoritesRoute
import com.baris.screenshotvault.feature.gallery.GalleryRoute
import com.baris.screenshotvault.feature.home.HomeActions
import com.baris.screenshotvault.feature.home.HomeRoute
import com.baris.screenshotvault.feature.review.ReviewRoute
import com.baris.screenshotvault.feature.search.SearchRoute
import com.baris.screenshotvault.feature.settings.SettingsPage
import com.baris.screenshotvault.feature.settings.SettingsPageScreen
import com.baris.screenshotvault.feature.settings.SettingsScreen
import com.baris.screenshotvault.feature.share.SafeShareRoute
import com.baris.screenshotvault.core.premium.PremiumFeature
import com.baris.screenshotvault.feature.premium.LocalPremiumDoor
import com.baris.screenshotvault.feature.premium.PremiumScreen
import com.baris.screenshotvault.feature.premium.WithAds
import androidx.compose.runtime.CompositionLocalProvider
import com.baris.screenshotvault.feature.premium.PremiumOnly

private const val DETAIL_ROUTE = "detail/{id}"
private const val SETTINGS_ROUTE = "settings"
private const val SETTINGS_PAGE_ROUTE = "settings/{page}"
private const val PREMIUM_ROUTE = "premium?feature={feature}"
private const val SHARE_ROUTE = "share/{id}"
private const val GALLERY_ROUTE = "gallery"
private const val COLLECTIONS_ROUTE = "collections"
private const val TOOLS_ROUTE = "tools"
private const val BACKUP_ROUTE = "backup"
private const val FAVORITES_ROUTE = "favorites"
private const val ALBUMS_ROUTE = "albums?pick={pick}"
private const val REVIEW_ROUTE = "review"
private const val CATEGORY_ROUTE = "category/{key}"
private const val TAGS_ROUTE = "tags"
private const val TAG_ROUTE = "tag/{id}"
private const val SMART_ROUTE = "smart"
private const val SMART_ALBUM_ROUTE = "smart/{id}"
private const val RELATIONS_ROUTE = "relations/{id}"
private const val SEARCH_ROUTE = "search"
private const val CLEANUP_ROUTE = "cleanup/{kind}?category={category}"
private const val SORT_ROUTE = "sort"
private const val COMPARE_ROUTE = "compare/{ids}"
private const val PRODUCT_ROUTE = "product/{id}"
private const val TRIP_ROUTE = "trip/{id}"
private const val SENSITIVE_ROUTE = "sensitive/{kind}"

/** Screens that use the whole height and have a way back instead of the tabs. */
private val fullScreen = setOf(DETAIL_ROUTE, SORT_ROUTE, PREMIUM_ROUTE, SHARE_ROUTE, RELATIONS_ROUTE, COMPARE_ROUTE, SENSITIVE_ROUTE, Tool.ASSISTANT.route)

private val idArgument = listOf(navArgument("id") { type = NavType.LongType })

/** Short, so that moving about feels immediate. */
private const val FADE_MS = 160

/** The tools and the screens inside them. They can be opened from Home too, see [marks]. */
private val toolScreens = setOf(
    PRODUCT_ROUTE, TRIP_ROUTE, TAGS_ROUTE, TAG_ROUTE, Tool.FINANCE.route,
    Tool.PRODUCTS.route, Tool.TRIPS.route, Tool.REMINDERS.route, Tool.STATISTICS.route,
)

/** The tabs. [children] are the screens inside a tab, which keep it marked in the bar. */
enum class TopDestination(
    val route: String,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
    val children: Set<String> = emptySet(),
) {
    Home(
        "home", R.string.nav_home, R.drawable.ic_home, R.drawable.ic_home_filled,
        setOf(
            GALLERY_ROUTE, COLLECTIONS_ROUTE, BACKUP_ROUTE, FAVORITES_ROUTE, ALBUMS_ROUTE, REVIEW_ROUTE, CATEGORY_ROUTE, TAGS_ROUTE, TAG_ROUTE,
            SMART_ROUTE, SMART_ALBUM_ROUTE, SETTINGS_ROUTE, SETTINGS_PAGE_ROUTE, SEARCH_ROUTE,
        ) + toolScreens,
    ),
    Storage(Tool.STORAGE.route, R.string.storage_title, R.drawable.ic_storage, R.drawable.ic_storage, setOf(CLEANUP_ROUTE)),
    Tools(TOOLS_ROUTE, R.string.tools_title, R.drawable.ic_grid, R.drawable.ic_grid, toolScreens),
    Vault(Tool.VAULT.route, R.string.nav_vault, R.drawable.ic_lock, R.drawable.ic_lock),
}

/** Whether this tab is the marked one. A tool belongs to the tab it was opened from: Tools, or else Home. */
private fun TopDestination.marks(current: String?, underTools: Boolean): Boolean {
    if (current == route) return true
    if (current !in children) return false
    return current !in toolScreens || (this == TopDestination.Tools) == underTools
}

private fun NavHostController.openTopLevel(destination: TopDestination) {
    navigate(destination.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Touching the tab the user is already in goes back to its first screen. */
private fun NavHostController.selectTab(destination: TopDestination, current: String?, underTools: Boolean) {
    if (destination.marks(current, underTools) && popBackStack(destination.route, inclusive = false)) return
    openTopLevel(destination)
}

private fun NavHostController.open(route: String) = navigate(route) { launchSingleTop = true }

/** [openReminders] is set when the app was opened from a reminder. */
@Composable
fun VaultNavHost(prefs: AppPrefs, openReminders: Boolean = false, onRemindersOpened: () -> Unit = {}) {
    val navController = rememberNavController()
    val entry by navController.currentBackStackEntryAsState()
    // Set when Home's search bar is touched, so that the keyboard is ready without a second touch.
    var focusSearch by remember { mutableStateOf(false) }

    val importer: ImportButtonViewModel = hiltViewModel()
    val pick = rememberImagePicker { uris ->
        if (uris.isNotEmpty()) {
            importer.import(uris)
            // The gallery shows how far it is.
            navController.open(GALLERY_ROUTE)
        }
    }

    var adding by rememberSaveable { mutableStateOf(false) }
    if (adding) {
        AddSheet(
            onDismiss = { adding = false },
            onImages = { adding = false; pick() },
            onFolder = { adding = false; navController.navigate("albums?pick=true") },
        )
    }

    val door: (PremiumFeature?) -> Unit = { navController.open(if (it == null) "premium" else "premium?feature=${it.name}") }
    CompositionLocalProvider(LocalPremiumDoor provides door) { WithAds { Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            val current = entry?.destination?.route
            val underTools = remember(entry) { runCatching { navController.getBackStackEntry(TOOLS_ROUTE) }.isSuccess }
            if (current !in fullScreen) Column {
                VaultBar(current, underTools, { adding = true }) { navController.selectTab(it, current, underTools) }
            }
        },
    ) { padding ->
        NavHost(
            navController,
            startDestination = TopDestination.Home.route,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { fadeIn(tween(FADE_MS)) },
            exitTransition = { fadeOut(tween(FADE_MS)) },
        ) {
            val openDetail: (Long) -> Unit = { navController.open("detail/$it") }
            // Storage has a tab of its own.
            val openTool: (Tool) -> Unit = { if (it == Tool.STORAGE) navController.openTopLevel(TopDestination.Storage) else navController.open(it.route) }
            composable(TopDestination.Home.route) {
                HomeRoute(
                    HomeActions(
                        onSearch = {
                            focusSearch = true
                            navController.open(SEARCH_ROUTE)
                        },
                        onTool = openTool,
                        onSettings = { navController.open(SETTINGS_ROUTE) },
                        onGallery = { navController.open(GALLERY_ROUTE) },
                        onAlbums = { navController.open("albums") },
                        onCollections = { navController.open(COLLECTIONS_ROUTE) },
                        onOpen = openDetail,
                        onCategory = { navController.open("category/${it.key}") },
                        onBackup = { navController.open(BACKUP_ROUTE) },
                    ),
                )
            }
            composable(GALLERY_ROUTE) { GalleryRoute(onOpen = openDetail) }
            composable(SEARCH_ROUTE) {
                SearchRoute(onBack = { navController.popBackStack() }, onOpen = openDetail, focus = focusSearch, onFocused = { focusSearch = false })
            }
            composable(COLLECTIONS_ROUTE) {
                CollectionsRoute(
                    onFavorites = { navController.open(FAVORITES_ROUTE) },
                    onAlbums = { navController.open("albums") },
                    onReview = { navController.open(REVIEW_ROUTE) },
                    onTags = { navController.open(TAGS_ROUTE) },
                    onSmart = { navController.open(SMART_ROUTE) },
                    onCategory = { navController.open("category/${it.key}") },
                )
            }
            composable(TOOLS_ROUTE) { ToolsScreen(onTool = { navController.open(it.route) }) }
            composable(FAVORITES_ROUTE) {
                FavoritesRoute(onBack = { navController.popBackStack() }, onOpen = openDetail)
            }
            composable(REVIEW_ROUTE) { ReviewRoute(onBack = { navController.popBackStack() }, onOpen = openDetail) }
            composable(SETTINGS_ROUTE) {
                SettingsScreen(
                    prefs, onBack = { navController.popBackStack() }, onPremium = { navController.open("premium") },
                    onBackup = { navController.open(BACKUP_ROUTE) }, onPage = { navController.open("settings/${it.name}") },
                )
            }
            composable(SETTINGS_PAGE_ROUTE) { entry ->
                val page = SettingsPage.entries.firstOrNull { it.name == entry.arguments?.getString("page") } ?: SettingsPage.PRIVACY
                SettingsPageScreen(page, prefs, onBack = { navController.popBackStack(SETTINGS_PAGE_ROUTE, inclusive = true) })
            }
            composable(PREMIUM_ROUTE, arguments = listOf(navArgument("feature") { type = NavType.StringType; nullable = true })) { entry ->
                val name = entry.arguments?.getString("feature")
                PremiumScreen(PremiumFeature.entries.firstOrNull { it.name == name }, onBack = { navController.popBackStack(PREMIUM_ROUTE, inclusive = true) })
            }
            composable(SHARE_ROUTE, arguments = idArgument) {
                val back: () -> Unit = { navController.popBackStack(SHARE_ROUTE, inclusive = true) }
                PremiumOnly(PremiumFeature.SAFE_SHARE, back) { SafeShareRoute(back) }
            }
            composable(BACKUP_ROUTE) { BackupScreen(onBack = { navController.popBackStack() }) }
            composable(ALBUMS_ROUTE, arguments = listOf(navArgument("pick") { type = NavType.BoolType; defaultValue = false })) { entry ->
                AlbumImportRoute(
                    pickAtOnce = entry.arguments?.getBoolean("pick") == true,
                    onBack = { navController.popBackStack() },
                    onImportStarted = {
                        // The gallery shows the progress; Collections should not come back to a finished choice.
                        navController.popBackStack()
                        navController.open(GALLERY_ROUTE)
                    },
                )
            }
            composable(CATEGORY_ROUTE, arguments = listOf(navArgument("key") { type = NavType.StringType })) {
                CategoryRoute(onBack = { navController.popBackStack() }, onOpen = openDetail)
            }
            composable(TAGS_ROUTE) { TagsRoute(onBack = { navController.popBackStack() }, onTag = { navController.open("tag/$it") }) }
            composable(TAG_ROUTE, arguments = idArgument) { TagRoute(onBack = { navController.popBackStack() }, onOpen = openDetail) }
            composable(SMART_ROUTE) {
                SmartAlbumsRoute(onBack = { navController.popBackStack() }, onAlbum = { navController.open("smart/$it") })
            }
            composable(SMART_ALBUM_ROUTE, arguments = idArgument) {
                SmartAlbumRoute(onBack = { navController.popBackStack() }, onOpen = openDetail)
            }
            composable(TopDestination.Storage.route) {
                StorageRoute(
                    onCleanup = { kind, category -> navController.open("cleanup/${kind.name}" + if (category == null) "" else "?category=$category") },
                    onSort = { navController.open(SORT_ROUTE) },
                )
            }
            composable(SORT_ROUTE) { SortRoute(onBack = { navController.popBackStack(SORT_ROUTE, inclusive = true) }) }
            composable(CLEANUP_ROUTE, arguments = listOf(navArgument("category") { type = NavType.StringType; nullable = true })) {
                CleanupRoute(
                    onBack = { navController.popBackStack() }, onOpen = openDetail,
                    onCompare = { ids -> navController.open("compare/${ids.joinToString(",")}") },
                )
            }
            composable(COMPARE_ROUTE) { CompareRoute(onBack = { navController.popBackStack() }) }
            composable(Tool.VAULT.route) {
                VaultRoute(onBack = { navController.popBackStack() }, onOpen = openDetail, onFound = { navController.open("sensitive/${it.name}") })
            }
            composable(SENSITIVE_ROUTE) { SensitiveRoute(onBack = { navController.popBackStack(SENSITIVE_ROUTE, inclusive = true) }, onOpen = openDetail) }
            composable(Tool.FINANCE.route) { PremiumOnly(PremiumFeature.FINANCE, onBack = { navController.popBackStack() }) { FinanceRoute(onBack = { navController.popBackStack() }, onOpen = openDetail) } }
            composable(Tool.PRODUCTS.route) { PremiumOnly(PremiumFeature.PRODUCTS, onBack = { navController.popBackStack() }) { ProductsRoute(onBack = { navController.popBackStack() }, onProduct = { navController.open("product/$it") }, onOpen = openDetail) } }
            composable(PRODUCT_ROUTE, arguments = idArgument) { ProductRoute(onBack = { navController.popBackStack() }, onOpen = openDetail) }
            composable(Tool.TRIPS.route) { PremiumOnly(PremiumFeature.TRIPS, onBack = { navController.popBackStack() }) { TripsRoute(onBack = { navController.popBackStack() }, onTrip = { navController.open("trip/$it") }) } }
            composable(TRIP_ROUTE, arguments = idArgument) { TripRoute(onBack = { navController.popBackStack(TRIP_ROUTE, inclusive = true) }, onOpen = openDetail) }
            composable(Tool.REMINDERS.route) { RemindersRoute(onBack = { navController.popBackStack() }, onOpen = openDetail) }
            composable(Tool.STATISTICS.route) { PremiumOnly(PremiumFeature.STATISTICS, onBack = { navController.popBackStack() }) { StatisticsRoute(onBack = { navController.popBackStack() }, onTool = openTool, onTags = { navController.open(TAGS_ROUTE) }) } }
            composable(Tool.ASSISTANT.route) { AssistantRoute(onBack = { navController.popBackStack() }, onOpen = openDetail) }
            composable(DETAIL_ROUTE, arguments = idArgument) {
                DetailRoute(
                    onBack = { navController.popBackStack(DETAIL_ROUTE, inclusive = true) },
                    // Not "single top": one image leads to another, and back again.
                    onOpen = { id -> navController.navigate("detail/$id") },
                    onRelations = { id -> navController.navigate("relations/$id") },
                    onProduct = { id -> navController.navigate("product/$id") },
                    onSafeShare = { id -> navController.open("share/$id") },
                )
            }
            composable(RELATIONS_ROUTE, arguments = idArgument) {
                RelationsRoute(
                    onBack = { navController.popBackStack() },
                    onOpen = { id -> navController.navigate("detail/$id") },
                    onCenter = { id -> navController.navigate("relations/$id") },
                )
            }
        }
    }
    } }
    LaunchedEffect(openReminders) {
        if (openReminders) {
            // The host has to know its screens first.
            navController.currentBackStackEntryFlow.first()
            navController.open(Tool.REMINDERS.route)
            onRemindersOpened()
        }
    }
}

@Composable
private fun VaultBar(current: String?, underTools: Boolean, onImport: () -> Unit, onSelect: (TopDestination) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().navigationBarsPadding().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                TopDestination.entries.forEach { destination ->
                    // In the middle, with two tabs on each side.
                    if (destination == TopDestination.Tools) ImportButton(onImport, Modifier.weight(1f))
                    val selected = destination.marks(current, underTools)
                    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    Column(
                        Modifier.weight(1f).heightIn(min = 52.dp).selectable(selected, role = Role.Tab) { onSelect(destination) }.padding(vertical = 6.dp),
                        Arrangement.Center, Alignment.CenterHorizontally,
                    ) {
                        Icon(painterResource(if (selected) destination.selectedIcon else destination.icon), null, Modifier.size(22.dp), color)
                        Text(
                            stringResource(destination.label), color = color, style = MaterialTheme.typography.labelSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Box(
                            Modifier.padding(top = 4.dp).size(width = 28.dp, height = 3.dp)
                                .background(if (selected) color else Color.Transparent, CircleShape),
                        )
                    }
                }
            }
        }
    }
}

/** What the button in the middle can add. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSheet(onDismiss: () -> Unit, onImages: () -> Unit, onFolder: () -> Unit) {
    ModalBottomSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().padding(start = ScreenEdge, end = ScreenEdge, bottom = 28.dp), Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.add_title), style = MaterialTheme.typography.titleLarge)
            Group {
                GroupRow(stringResource(R.string.add_images), Modifier.clickable(onClick = onImages), R.drawable.ic_gallery, stringResource(R.string.add_images_text)) { Chevron() }
                GroupRow(stringResource(R.string.add_folder), Modifier.clickable(onClick = onFolder), R.drawable.ic_folder, stringResource(R.string.add_folder_text)) { Chevron() }
            }
        }
    }
}

/** The main action of the app, so it stands out from the tabs around it. */
@Composable
private fun ImportButton(onClick: () -> Unit, modifier: Modifier) {
    Box(modifier.padding(vertical = 6.dp), Alignment.Center) {
        Surface(
            onClick, Modifier.size(56.dp), shape = CircleShape, shadowElevation = 6.dp,
            color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_title), Modifier.size(30.dp))
            }
        }
    }
}

@HiltViewModel
class ImportButtonViewModel @Inject constructor(private val imports: ImportManager) : ViewModel() {
    fun import(uris: List<String>) = imports.import(uris)
}
