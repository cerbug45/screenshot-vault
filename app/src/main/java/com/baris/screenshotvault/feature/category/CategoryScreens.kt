package com.baris.screenshotvault.feature.category

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baris.screenshotvault.R
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.OcrStatus
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.feature.gallery.GridStateContent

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
private fun Header(title: String, onBack: () -> Unit) {
    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_back), contentDescription = stringResource(R.string.back))
        }
        Text(title, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable
fun CategoriesRoute(
    onBack: () -> Unit,
    onOpenCategory: (CatalogCategory) -> Unit,
    viewModel: CategoriesViewModel = hiltViewModel(),
) {
    val counts by viewModel.counts.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Header(stringResource(R.string.categories), onBack)
        val current = counts
        if (current == null) {
            Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(CatalogCategory.sorted) { category ->
                    ListItem(
                        headlineContent = { Text(stringResource(category.label)) },
                        trailingContent = { Text((current[category] ?: 0).toString()) },
                        modifier = Modifier.clickable { onOpenCategory(category) },
                    )
                }
            }
        }
    }
}

@Composable
fun CategoryRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: CategoryViewModel = hiltViewModel()) {
    val grid by viewModel.grid.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Header(stringResource(viewModel.category.label), onBack)
        GridStateContent(grid, emptyMessage = R.string.empty_category, onRetry = viewModel::retry, onOpen = onOpen)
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
    HorizontalDivider()
    Text(stringResource(R.string.category_title), style = MaterialTheme.typography.titleMedium)
    val category = item.category
    Text(
        stringResource(
            when {
                category != null -> category.label
                item.ocrStatus == OcrStatus.COMPLETED -> R.string.category_none
                else -> R.string.category_waiting
            },
        ),
    )
    item.subcategory?.let { Text(stringResource(it.label)) }
    if (category != null) {
        Text(
            stringResource(if (item.categoryIsManual) R.string.category_manual else R.string.category_automatic),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(onClick = { choosing = true }) { Text(stringResource(R.string.category_change)) }
        if (category != null && category.subcategories.isNotEmpty()) {
            OutlinedButton(onClick = { choosingFor = category.key }) {
                Text(stringResource(R.string.subcategory_change))
            }
        }
        TextButton(onClick = onRecalculate) { Text(stringResource(R.string.category_recalculate)) }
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
                    Row(Modifier.fillMaxWidth().clickable { choose() }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = option == selected, onClick = { choose() })
                        Text(stringResource(label(option)))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
