package com.baris.screenshotvault.feature.category

import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.Image
import androidx.compose.ui.platform.LocalDensity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.OcrStatus
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.feature.gallery.GridStateContent
import java.text.NumberFormat
import kotlin.math.roundToInt

@get:StringRes
val CatalogCategory.label: Int
    get() = when (this) {
        CatalogCategory.SHOPPING -> R.string.category_shopping
        CatalogCategory.RECEIPTS -> R.string.category_receipts
        CatalogCategory.TRAVEL -> R.string.category_travel
        CatalogCategory.FOOD -> R.string.category_food
        CatalogCategory.SOCIAL -> R.string.category_social
        CatalogCategory.WORK_EDUCATION -> R.string.category_work_education
        CatalogCategory.DOCUMENTS -> R.string.category_documents
        CatalogCategory.TECHNOLOGY -> R.string.category_technology
        CatalogCategory.OTHER -> R.string.category_other
        CatalogCategory.FINANCE -> R.string.category_finance
        CatalogCategory.HEALTH -> R.string.category_health
        CatalogCategory.PEOPLE_PETS -> R.string.category_people_pets
        CatalogCategory.NATURE -> R.string.category_nature
        CatalogCategory.ENTERTAINMENT -> R.string.category_entertainment
    }

@get:DrawableRes
val CatalogCategory.icon: Int
    get() = when (this) {
        CatalogCategory.SHOPPING -> R.drawable.ic_category_shopping
        CatalogCategory.RECEIPTS -> R.drawable.ic_category_receipts
        CatalogCategory.TRAVEL -> R.drawable.ic_category_travel
        CatalogCategory.FOOD -> R.drawable.ic_category_food
        CatalogCategory.SOCIAL -> R.drawable.ic_category_social
        CatalogCategory.WORK_EDUCATION -> R.drawable.ic_category_work_education
        CatalogCategory.DOCUMENTS -> R.drawable.ic_category_documents
        CatalogCategory.TECHNOLOGY -> R.drawable.ic_category_technology
        CatalogCategory.OTHER -> R.drawable.ic_category_other
        CatalogCategory.FINANCE -> R.drawable.ic_category_finance
        CatalogCategory.HEALTH -> R.drawable.ic_category_health
        CatalogCategory.PEOPLE_PETS -> R.drawable.ic_category_people_pets
        CatalogCategory.NATURE -> R.drawable.ic_category_nature
        CatalogCategory.ENTERTAINMENT -> R.drawable.ic_category_entertainment
    }

@get:StringRes
val Subcategory.label: Int
    get() = when (this) {
        Subcategory.SHOPPING_PRODUCT -> R.string.subcategory_shopping_product
        Subcategory.SHOPPING_CART_ORDER -> R.string.subcategory_shopping_cart_order
        Subcategory.SHOPPING_SHIPPING -> R.string.subcategory_shopping_shipping
        Subcategory.SHOPPING_COUPON_DEAL -> R.string.subcategory_shopping_coupon_deal
        Subcategory.SHOPPING_WISHLIST -> R.string.subcategory_shopping_wishlist
        Subcategory.RECEIPTS_MARKET_RECEIPT -> R.string.subcategory_receipts_market_receipt
        Subcategory.RECEIPTS_BILL -> R.string.subcategory_receipts_bill
        Subcategory.RECEIPTS_SUBSCRIPTION -> R.string.subcategory_receipts_subscription
        Subcategory.RECEIPTS_WARRANTY -> R.string.subcategory_receipts_warranty
        Subcategory.TRAVEL_FLIGHT -> R.string.subcategory_travel_flight
        Subcategory.TRAVEL_ACCOMMODATION -> R.string.subcategory_travel_accommodation
        Subcategory.TRAVEL_TICKET_TRANSPORT -> R.string.subcategory_travel_ticket_transport
        Subcategory.TRAVEL_MAP_LOCATION -> R.string.subcategory_travel_map_location
        Subcategory.TRAVEL_PLACE -> R.string.subcategory_travel_place
        Subcategory.FOOD_RECIPE -> R.string.subcategory_food_recipe
        Subcategory.FOOD_RESTAURANT_MENU -> R.string.subcategory_food_restaurant_menu
        Subcategory.FOOD_FOOD_PHOTO -> R.string.subcategory_food_food_photo
        Subcategory.FOOD_DELIVERY_ORDER -> R.string.subcategory_food_delivery_order
        Subcategory.SOCIAL_POST -> R.string.subcategory_social_post
        Subcategory.SOCIAL_CHAT -> R.string.subcategory_social_chat
        Subcategory.SOCIAL_PROFILE -> R.string.subcategory_social_profile
        Subcategory.SOCIAL_VIDEO -> R.string.subcategory_social_video
        Subcategory.SOCIAL_MEME -> R.string.subcategory_social_meme
        Subcategory.WORK_EDUCATION_MEETING -> R.string.subcategory_work_education_meeting
        Subcategory.WORK_EDUCATION_LECTURE_NOTE -> R.string.subcategory_work_education_lecture_note
        Subcategory.WORK_EDUCATION_EXAM_HOMEWORK -> R.string.subcategory_work_education_exam_homework
        Subcategory.WORK_EDUCATION_PRESENTATION -> R.string.subcategory_work_education_presentation
        Subcategory.WORK_EDUCATION_CAREER -> R.string.subcategory_work_education_career
        Subcategory.DOCUMENTS_IDENTITY -> R.string.subcategory_documents_identity
        Subcategory.DOCUMENTS_CONTRACT -> R.string.subcategory_documents_contract
        Subcategory.DOCUMENTS_OFFICIAL_LETTER -> R.string.subcategory_documents_official_letter
        Subcategory.DOCUMENTS_CERTIFICATE -> R.string.subcategory_documents_certificate
        Subcategory.DOCUMENTS_FORM -> R.string.subcategory_documents_form
        Subcategory.TECHNOLOGY_ERROR_SCREEN -> R.string.subcategory_technology_error_screen
        Subcategory.TECHNOLOGY_CODE -> R.string.subcategory_technology_code
        Subcategory.TECHNOLOGY_SETTINGS -> R.string.subcategory_technology_settings
        Subcategory.TECHNOLOGY_DEVICE -> R.string.subcategory_technology_device
        Subcategory.TECHNOLOGY_APP -> R.string.subcategory_technology_app
        Subcategory.FINANCE_BANK_RECEIPT -> R.string.subcategory_finance_bank_receipt
        Subcategory.FINANCE_CARD -> R.string.subcategory_finance_card
        Subcategory.FINANCE_INVESTMENT -> R.string.subcategory_finance_investment
        Subcategory.FINANCE_CRYPTO -> R.string.subcategory_finance_crypto
        Subcategory.FINANCE_TAX -> R.string.subcategory_finance_tax
        Subcategory.HEALTH_PRESCRIPTION_MEDICATION -> R.string.subcategory_health_prescription_medication
        Subcategory.HEALTH_LAB_RESULT -> R.string.subcategory_health_lab_result
        Subcategory.HEALTH_APPOINTMENT -> R.string.subcategory_health_appointment
        Subcategory.HEALTH_FITNESS -> R.string.subcategory_health_fitness
        Subcategory.PEOPLE_PETS_PEOPLE -> R.string.subcategory_people_pets_people
        Subcategory.PEOPLE_PETS_SELFIE -> R.string.subcategory_people_pets_selfie
        Subcategory.PEOPLE_PETS_EVENT -> R.string.subcategory_people_pets_event
        Subcategory.PEOPLE_PETS_PET -> R.string.subcategory_people_pets_pet
        Subcategory.NATURE_LANDSCAPE -> R.string.subcategory_nature_landscape
        Subcategory.NATURE_PLANT -> R.string.subcategory_nature_plant
        Subcategory.NATURE_ANIMAL -> R.string.subcategory_nature_animal
        Subcategory.ENTERTAINMENT_MOVIE_SERIES -> R.string.subcategory_entertainment_movie_series
        Subcategory.ENTERTAINMENT_MUSIC -> R.string.subcategory_entertainment_music
        Subcategory.ENTERTAINMENT_GAME -> R.string.subcategory_entertainment_game
        Subcategory.ENTERTAINMENT_SPORT -> R.string.subcategory_entertainment_sport
        Subcategory.ENTERTAINMENT_BOOK -> R.string.subcategory_entertainment_book
    }

@Composable
fun CategoryRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: CategoryViewModel = hiltViewModel()) {
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(viewModel.category.label), onBack)
        GridStateContent(
            grid,
            emptyMessage = R.string.empty_category,
            onRetry = viewModel::retry,
            onOpen = onOpen,
            emptyIcon = viewModel.category.icon,
        )
    }
}

@get:DrawableRes
val CatalogCategory.cover: Int
    get() = when (this) {
        CatalogCategory.SHOPPING -> R.drawable.cover_shopping
        CatalogCategory.RECEIPTS -> R.drawable.cover_receipts
        CatalogCategory.TRAVEL -> R.drawable.cover_travel
        CatalogCategory.FOOD -> R.drawable.cover_food
        CatalogCategory.SOCIAL -> R.drawable.cover_social
        CatalogCategory.WORK_EDUCATION -> R.drawable.cover_work_education
        CatalogCategory.DOCUMENTS -> R.drawable.cover_documents
        CatalogCategory.TECHNOLOGY -> R.drawable.cover_technology
        CatalogCategory.OTHER -> R.drawable.cover_other
        CatalogCategory.FINANCE -> R.drawable.cover_finance
        CatalogCategory.HEALTH -> R.drawable.cover_health
        CatalogCategory.PEOPLE_PETS -> R.drawable.cover_people_pets
        CatalogCategory.NATURE -> R.drawable.cover_nature
        CatalogCategory.ENTERTAINMENT -> R.drawable.cover_entertainment
    }

/** A picture for the category, with its name and how many images it has underneath. */
@Composable
fun CategoryCard(category: CatalogCategory, count: Int, onOpen: (CatalogCategory) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clip(MaterialTheme.shapes.medium).clickable { onOpen(category) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Image(
            painterResource(category.cover), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.medium),
        )
        Text(
            stringResource(category.label), style = MaterialTheme.typography.titleSmall,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 4.dp),
        )
        Text(
            NumberFormat.getIntegerInstance().format(count), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 4.dp),
        )
    }
}

/** Categories side by side: three to a row, fewer when the type is large. */
@Composable
fun CategoryTiles(categories: List<Pair<CatalogCategory, Int>>, onOpen: (CatalogCategory) -> Unit, modifier: Modifier = Modifier) {
    val columns = if (LocalDensity.current.fontScale > 1.3f) 2 else 3
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        categories.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (category, count) -> CategoryCard(category, count, onOpen, Modifier.weight(1f)) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Tiles in one row are equally tall, whatever the length of their names. */
@Composable
fun <T> TileGrid(entries: List<T>, onOpen: (T) -> Unit, modifier: Modifier = Modifier, tile: @Composable (T) -> Unit) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Larger type needs wider tiles, or the names would break in the middle of a word.
        val width = TILE_ICON + TILE_NAME * LocalDensity.current.fontScale
        val columns = ((maxWidth + TILE_GAP) / (width + TILE_GAP)).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(TILE_GAP)) {
            entries.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
                    row.forEach { entry ->
                        Surface(
                            { onOpen(entry) }, Modifier.weight(1f).fillMaxHeight(), shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) { tile(entry) }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/** The icon and the space around it, and room for a name at the normal type size. */
private val TILE_ICON = 62.dp
private val TILE_NAME = 88.dp
private val TILE_GAP = 12.dp

@Composable
fun Tile(@DrawableRes icon: Int, label: String, text: String? = null, active: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.heightIn(min = if (text == null) 64.dp else 84.dp).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = if (active) colors.primary else colors.outline)
        Column {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = if (active) colors.onSurface else colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

/** The category and subcategory on the detail screen, with the manual choices and the way back to automatic. */
@Composable
fun CategorySection(
    item: Screenshot,
    onSelect: (CatalogCategory) -> Unit,
    onSelectSubcategory: (CatalogCategory, Subcategory?) -> Unit,
    onRecalculate: () -> Unit,
    outdated: Boolean,
    onOutdated: () -> Unit,
    onOutdatedDismiss: () -> Unit,
) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    // The key of the category whose subcategories are being offered.
    var choosingFor by rememberSaveable { mutableStateOf<String?>(null) }
    val category = item.category
    Group {
        GroupRow(
            title = stringResource(
                when {
                    category != null -> category.label
                    item.ocrStatus == OcrStatus.COMPLETED -> R.string.category_none
                    else -> R.string.category_title
                },
            ),
            icon = category?.icon ?: R.drawable.ic_category,
            text = when {
                category == null && item.ocrStatus == OcrStatus.COMPLETED -> null
                category == null -> stringResource(R.string.category_waiting)
                item.categoryIsManual -> stringResource(R.string.category_manual)
                else -> item.confidence?.let { stringResource(R.string.category_automatic_sure, (it * 100).roundToInt()) }
                    ?: stringResource(R.string.category_automatic)
            },
            modifier = Modifier.clickable(onClickLabel = stringResource(R.string.category_change)) { choosing = true },
        ) { Chevron() }
        if (category != null && category.subcategories.isNotEmpty()) {
            GroupRow(
                title = stringResource(item.subcategory?.label ?: R.string.subcategory_none),
                icon = R.drawable.ic_tag,
                text = stringResource(R.string.subcategory_title),
                modifier = Modifier.clickable(onClickLabel = stringResource(R.string.subcategory_change)) {
                    choosingFor = category.key
                },
            ) { Chevron() }
        }
        TextButton(onClick = onRecalculate, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text(stringResource(R.string.category_recalculate))
        }
    }
    if (choosing) {
        ChoiceDialog(
            title = R.string.category_change,
            options = CatalogCategory.sorted,
            selected = category,
            label = { it.label },
            onSelect = onSelect,
            onDismiss = { choosing = false },
        )
    }
    // The category can change under an open dialog. Its choices are then void and the user is told.
    LaunchedEffect(choosingFor, category) {
        if (choosingFor != null && choosingFor != category?.key) {
            choosingFor = null
            onOutdated()
        }
    }
    if (category != null && choosingFor == category.key) {
        ChoiceDialog(
            title = R.string.subcategory_change,
            options = listOf<Subcategory?>(null) + category.subcategories,
            selected = item.subcategory,
            label = { it?.label ?: R.string.subcategory_none },
            onSelect = { onSelectSubcategory(category, it) },
            onDismiss = { choosingFor = null },
        )
    }
    if (outdated) {
        AlertDialog(
            onDismissRequest = onOutdatedDismiss,
            text = { Text(stringResource(R.string.subcategory_outdated)) },
            confirmButton = {
                TextButton(onClick = onOutdatedDismiss) { Text(stringResource(android.R.string.ok)) }
            },
        )
    }
}

@Composable
private fun <T> ChoiceDialog(
    @StringRes title: Int,
    options: List<T>,
    selected: T?,
    label: (T) -> Int,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { option ->
                    val choose = {
                        onDismiss()
                        onSelect(option)
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                            .selectable(selected = option == selected, role = Role.RadioButton, onClick = choose)
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = option == selected, onClick = null)
                        Text(stringResource(label(option)), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

/** Lets the user file one image or several under a category. */
@Composable
fun CategoryPicker(selected: CatalogCategory?, onDismiss: () -> Unit, onSelect: (CatalogCategory) -> Unit) = ChoiceDialog(
    title = R.string.category_change, options = CatalogCategory.sorted, selected = selected, label = { it.label },
    onSelect = onSelect, onDismiss = onDismiss,
)
