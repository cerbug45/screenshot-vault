package com.baris.screenshotvault.feature.product

import com.baris.screenshotvault.feature.reminder.WarrantyReminderButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.database.DocumentEntity
import com.baris.screenshotvault.core.database.LifeDao
import com.baris.screenshotvault.core.database.PriceEntryEntity
import com.baris.screenshotvault.core.database.ProductEntity
import com.baris.screenshotvault.core.designsystem.Loading
import com.baris.screenshotvault.core.designsystem.Chevron
import com.baris.screenshotvault.core.designsystem.ConfirmDialog
import com.baris.screenshotvault.core.designsystem.DayField
import com.baris.screenshotvault.core.designsystem.EditDialog
import com.baris.screenshotvault.core.designsystem.EmptyState
import com.baris.screenshotvault.core.designsystem.FactRow
import com.baris.screenshotvault.core.designsystem.Group
import com.baris.screenshotvault.core.designsystem.GroupRow
import com.baris.screenshotvault.core.designsystem.LineChart
import com.baris.screenshotvault.core.designsystem.MoneyField
import com.baris.screenshotvault.core.designsystem.MoreMenu
import com.baris.screenshotvault.core.designsystem.ScreenEdge
import com.baris.screenshotvault.core.designsystem.ScreenHeader
import com.baris.screenshotvault.core.designsystem.SectionTitle
import com.baris.screenshotvault.core.designsystem.TextFieldRow
import com.baris.screenshotvault.core.designsystem.moneyInput
import com.baris.screenshotvault.core.designsystem.shown
import com.baris.screenshotvault.core.designsystem.shownMoney
import com.baris.screenshotvault.core.insight.DocumentReader
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.Money
import com.baris.screenshotvault.core.insight.MoneyReader
import com.baris.screenshotvault.core.insight.Products
import com.baris.screenshotvault.domain.model.Screenshot
import com.baris.screenshotvault.domain.repository.ScreenshotRepository
import com.baris.screenshotvault.feature.detail.documentType
import com.baris.screenshotvault.feature.gallery.ScreenshotThumbnail
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

val ProductEntity.warrantyEnd: LocalDate? get() = Products.warrantyEnd(day?.let(LocalDate::ofEpochDay), warrantyMonths)

data class ProductRow(val product: ProductEntity, val latest: PriceEntryEntity?)

/** [warranties] are guarantee cards that state an end themselves. */
data class ProductsState(val products: List<ProductRow>, val warranties: List<DocumentEntity>)

@HiltViewModel
class ProductsViewModel @Inject constructor(private val dao: LifeDao) : ViewModel() {
    val state: StateFlow<ProductsState?> = combine(
        dao.observeProducts(), dao.observeLatestPrices(), dao.observeDocuments(listOf(DocumentType.WARRANTY.name)),
    ) { products, prices, warranties ->
        val latest = prices.associateBy { it.productId }
        ProductsState(products.map { ProductRow(it, latest[it.id]) }, warranties.sortedByDescending { it.endDay ?: it.day ?: 0 })
    }
        .catch { emit(ProductsState(emptyList(), emptyList())) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val mutableAdded = MutableStateFlow<Long?>(null)
    val added = mutableAdded.asStateFlow()

    fun addedShown() { mutableAdded.value = null }

    /** What it was bought for is the first price in its history. */
    fun add(product: ProductEntity) {
        viewModelScope.launch {
            try {
                val id = dao.addProduct(product)
                val price = product.priceMinor
                if (price != null && product.currency != null) {
                    dao.addPrice(PriceEntryEntity(productId = id, day = product.day ?: LocalDate.now().toEpochDay(), amountMinor = price, currency = product.currency, screenshotId = product.screenshotId))
                }
                mutableAdded.value = id
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Nothing was added, and the list shows that.
            }
        }
    }
}

@Composable
fun ProductsRoute(onBack: () -> Unit, onProduct: (Long) -> Unit, onOpen: (Long) -> Unit, viewModel: ProductsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(stringResource(R.string.products_title), onBack)
        val current = state ?: return@Column Loading()
        if (current.products.isEmpty() && current.warranties.isEmpty()) {
            EmptyState(R.drawable.ic_product, stringResource(R.string.products_empty), Modifier.weight(1f))
        } else {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = ScreenEdge)) {
                if (current.products.isNotEmpty()) {
                    Group {
                        current.products.forEach { (product, latest) ->
                            GroupRow(product.name, Modifier.clickable { onProduct(product.id) }, R.drawable.ic_product, product.warrantyEnd?.let { warranty(it) }) {
                                latest?.let { Text(shownMoney(it.amountMinor, it.currency), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                                Chevron()
                            }
                        }
                    }
                }
                if (current.warranties.isNotEmpty()) {
                    SectionTitle(stringResource(R.string.product_warranty_documents), Modifier.padding(top = 8.dp))
                    Group {
                        current.warranties.forEach { document ->
                            GroupRow(
                                document.merchant ?: stringResource(R.string.doc_warranty), Modifier.clickable { onOpen(document.screenshotId) }, R.drawable.ic_shield,
                                document.endDay?.let { warranty(LocalDate.ofEpochDay(it)) },
                            ) { Chevron() }
                        }
                    }
                }
            }
        }
        Button({ adding = true }, Modifier.fillMaxWidth().padding(horizontal = ScreenEdge, vertical = 12.dp).heightIn(min = 48.dp)) {
            Text(stringResource(R.string.product_add))
        }
    }
    if (adding) ProductEditor(R.string.product_add, ProductEntity(name = "", createdAt = System.currentTimeMillis()), { adding = false }) { adding = false; viewModel.add(it) }
}

@Composable
private fun warranty(end: LocalDate): String {
    val left = Products.daysLeft(end, LocalDate.now()).toInt()
    return if (left < 0) stringResource(R.string.product_warranty_over, end.shown())
    else stringResource(R.string.product_warranty_until, end.shown()) + " · " + pluralStringResource(R.plurals.product_days_left, left, left)
}

/** On the detail screen of a receipt: takes over what was read, to be checked before it is kept. */
@Composable
fun AddProductButton(document: DocumentEntity, text: String, onAdded: (Long) -> Unit, viewModel: ProductsViewModel = hiltViewModel()) {
    val type = document.documentType
    if (!type.spending && type != DocumentType.ORDER && type != DocumentType.WARRANTY) return
    val added by viewModel.added.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(added) {
        added?.let(onAdded)
        viewModel.addedShown()
    }
    TextButton({ editing = true }) { Text(stringResource(R.string.product_add_from)) }
    if (editing) ProductEditor(R.string.product_add_from, suggestion(document, text), { editing = false }) { editing = false; viewModel.add(it) }
}

/** The dearest item, which is the one worth keeping track of. A receipt with a single item is about nothing else. */
internal fun suggestion(document: DocumentEntity, text: String): ProductEntity {
    val item = DocumentReader.readItems(document.items).maxByOrNull { it.minor ?: 0 }
    val read = Products.read(item?.name ?: text.lines().map { it.trim() }.firstOrNull { Products.read(it).model != null && it.length <= 60 }.orEmpty())
    return ProductEntity(
        name = read.name, brand = read.brand, model = read.model, screenshotId = document.screenshotId, day = document.day,
        priceMinor = item?.minor ?: document.totalMinor, currency = document.currency, createdAt = System.currentTimeMillis(),
    )
}

@Composable
private fun ProductEditor(title: Int, product: ProductEntity, onDismiss: () -> Unit, onSave: (ProductEntity) -> Unit) {
    var name by rememberSaveable { mutableStateOf(product.name) }
    var brand by rememberSaveable { mutableStateOf(product.brand.orEmpty()) }
    var model by rememberSaveable { mutableStateOf(product.model.orEmpty()) }
    var day by rememberSaveable { mutableStateOf(product.day) }
    var price by rememberSaveable { mutableStateOf(moneyInput(product.priceMinor)) }
    var target by rememberSaveable { mutableStateOf(moneyInput(product.targetMinor)) }
    var currency by rememberSaveable { mutableStateOf(product.currency ?: MoneyReader.currencies.first()) }
    var months by rememberSaveable { mutableStateOf(product.warrantyMonths?.toString().orEmpty()) }
    val readable = listOf(price, target).all { it.isBlank() || MoneyReader.parse(it) != null }
    EditDialog(
        stringResource(title), onDismiss, canSave = name.isNotBlank() && readable,
        onSave = {
            onSave(
                product.copy(
                    name = name.trim(), brand = brand.trim().ifEmpty { null }, model = model.trim().ifEmpty { null }, day = day,
                    priceMinor = MoneyReader.parse(price), targetMinor = MoneyReader.parse(target), currency = currency, warrantyMonths = months.toIntOrNull()?.takeIf { it > 0 },
                ),
            )
        },
    ) {
        TextFieldRow(stringResource(R.string.product_name), name, { name = it })
        TextFieldRow(stringResource(R.string.product_brand), brand, { brand = it }, maxLength = 40)
        TextFieldRow(stringResource(R.string.product_model), model, { model = it }, maxLength = 40)
        DayField(stringResource(R.string.product_bought), day?.let(LocalDate::ofEpochDay), { day = it.toEpochDay() }) { day = null }
        OutlinedTextField(
            months, { if (it.length <= 3 && it.all(Char::isDigit)) months = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.product_months)) },
            singleLine = true, shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        MoneyField(stringResource(R.string.product_price), price, currency, { price = it }, { currency = it })
        OutlinedTextField(
            target, { if (it.length <= 16) target = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.product_target)) },
            singleLine = true, shape = MaterialTheme.shapes.medium, isError = target.isNotBlank() && MoneyReader.parse(target) == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
    }
}

/** A price of this product in an image that is not in its history yet. */
data class FoundPrice(val image: Screenshot, val day: LocalDate, val price: Money)

data class ProductState(val product: ProductEntity?, val prices: List<PriceEntryEntity>, val image: Screenshot?)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProductViewModel @Inject constructor(saved: SavedStateHandle, private val dao: LifeDao, private val repository: ScreenshotRepository) : ViewModel() {
    private val id: Long = checkNotNull(saved["id"])
    private val product = dao.observeProduct(id)

    val state: StateFlow<ProductState?> = combine(
        product, dao.observePrices(id), repository.observeByIds(product.map { listOfNotNull(it?.screenshotId) }),
    ) { product, prices, images -> ProductState(product, prices, images.firstOrNull()) }
        .catch { emit(ProductState(null, emptyList(), null)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val found: StateFlow<List<FoundPrice>> = combine(product.distinctUntilChanged(), dao.observePrices(id)) { product, prices -> product to prices }
        .transformLatest { (product, prices) ->
            emit(emptyList())
            if (product != null) emit(pricesOf(product, prices))
        }
        .flowOn(Dispatchers.Default)
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private suspend fun pricesOf(product: ProductEntity, prices: List<PriceEntryEntity>): List<FoundPrice> {
        val known = prices.mapNotNull { it.screenshotId }.toSet() + listOfNotNull(product.screenshotId)
        val ids = repository.findIds("\"${(product.model ?: product.name).replace("\"", "")}\"").filterNot { it in known }.take(50)
        return repository.observeByIds(flowOf(ids)).first().mapNotNull { image ->
            Products.priceIn(image.text, product.name, product.model)?.takeIf { it.currency != null }?.let { FoundPrice(image, dayOf(image), it) }
        }.sortedByDescending { it.day }
    }

    private fun dayOf(image: Screenshot) = Instant.ofEpochMilli(if (image.dateModified > 0) image.dateModified else image.dateAdded).atZone(ZoneId.systemDefault()).toLocalDate()

    private val mutableDeleted = MutableStateFlow(false)
    val deleted = mutableDeleted.asStateFlow()

    fun change(product: ProductEntity) = run {
        dao.changeProduct(id, product.name, product.brand, product.model, product.day, product.priceMinor, product.currency, product.warrantyMonths, product.targetMinor)
    }

    fun delete() = run {
        dao.deleteProduct(id)
        mutableDeleted.value = true
    }

    fun addPrice(day: LocalDate, amount: Long, currency: String, image: Long? = null) =
        run { dao.addPrice(PriceEntryEntity(productId = id, day = day.toEpochDay(), amountMinor = amount, currency = currency, screenshotId = image)) }

    fun deletePrice(price: Long) = run { dao.deletePrice(price) }

    private fun run(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Nothing was written; the screen shows what there is.
            }
        }
    }
}

@Composable
fun ProductRoute(onBack: () -> Unit, onOpen: (Long) -> Unit, viewModel: ProductViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val found by viewModel.found.collectAsStateWithLifecycle()
    val deleted by viewModel.deleted.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var pricing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(deleted) { if (deleted) onBack() }
    val current = state
    val product = current?.product
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(product?.name.orEmpty(), onBack) {
            if (product != null) MoreMenu(stringResource(R.string.product_edit) to { editing = true }, stringResource(R.string.product_delete) to { deleting = true })
        }
        if (product == null) return@Column
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = ScreenEdge, end = ScreenEdge, bottom = 24.dp), Arrangement.spacedBy(8.dp),
        ) {
            Facts(product)
            product.warrantyEnd?.let { WarrantyReminderButton(product.name, it, product.screenshotId, product.id) }
            current.image?.let { image ->
                Row(Modifier.clickable { onOpen(image.id) }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    ScreenshotThumbnail(image, onOpen, Modifier.size(56.dp, 74.dp))
                    Text(stringResource(R.string.product_receipt))
                }
            }
            SectionTitle(stringResource(R.string.product_history), action = stringResource(R.string.product_add_price), onAction = { pricing = true })
            Prices(product, current.prices, viewModel::deletePrice)
            if (found.isNotEmpty()) {
                SectionTitle(stringResource(R.string.product_found_prices))
                Group {
                    found.forEach { price ->
                        GroupRow(shownMoney(price.price.minor, price.price.currency), Modifier.clickable { onOpen(price.image.id) }, text = price.day.shown()) {
                            TextButton({ viewModel.addPrice(price.day, price.price.minor, price.price.currency!!, price.image.id) }) { Text(stringResource(R.string.product_add_price)) }
                        }
                    }
                }
            }
            Text(stringResource(R.string.product_offline), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (product == null) return
    if (editing) ProductEditor(R.string.product_edit, product, { editing = false }) { editing = false; viewModel.change(it) }
    if (pricing) PriceEditor(product.currency ?: MoneyReader.currencies.first(), { pricing = false }) { day, amount, currency -> pricing = false; viewModel.addPrice(day, amount, currency) }
    if (deleting) {
        ConfirmDialog(
            stringResource(R.string.product_delete), stringResource(R.string.product_delete_text), stringResource(R.string.delete), { deleting = false }, viewModel::delete,
        )
    }
}

@Composable
private fun Facts(product: ProductEntity) {
    Group {
        product.brand?.let { FactRow(stringResource(R.string.product_brand), it) }
        product.model?.let { FactRow(stringResource(R.string.product_model), it) }
        product.day?.let { FactRow(stringResource(R.string.product_bought), LocalDate.ofEpochDay(it).shown()) }
        product.priceMinor?.let { FactRow(stringResource(R.string.product_price), shownMoney(it, product.currency)) }
        product.targetMinor?.let { FactRow(stringResource(R.string.product_target), shownMoney(it, product.currency)) }
        product.warrantyEnd?.let { end ->
            val start = LocalDate.ofEpochDay(product.day!!)
            val passed = Products.daysLeft(LocalDate.now(), start).toFloat() / Products.daysLeft(end, start).coerceAtLeast(1)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                Text(warranty(end), style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator({ passed.coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Prices(product: ProductEntity, prices: List<PriceEntryEntity>, onDelete: (Long) -> Unit) {
    // Only one currency can be drawn on one scale.
    val same = prices.filter { it.currency == (product.currency ?: prices.lastOrNull()?.currency) }
    val target = product.targetMinor
    val latest = same.lastOrNull()
    if (target != null && latest != null && latest.amountMinor <= target) {
        Text(stringResource(R.string.product_target_reached), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
    }
    if (same.size > 1) {
        val amounts = same.map { it.amountMinor } + listOfNotNull(target)
        val low = amounts.min()
        val span = (amounts.max() - low).coerceAtLeast(1).toFloat()
        val first = same.first().day
        val days = (same.last().day - first).coerceAtLeast(1).toFloat()
        LineChart(
            same.map { Offset((it.day - first) / days, (it.amountMinor - low) / span) },
            stringResource(R.string.product_history) + ": " + same.joinToString { shownMoney(it.amountMinor, it.currency) }, target?.let { (it - low) / span },
        )
    }
    if (prices.isNotEmpty()) {
        Group {
            prices.asReversed().forEach { price ->
                GroupRow(shownMoney(price.amountMinor, price.currency), text = LocalDate.ofEpochDay(price.day).shown()) {
                    IconButton({ onDelete(price.id) }) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.product_delete_price), Modifier.size(18.dp)) }
                }
            }
        }
    }
}

@Composable
private fun PriceEditor(initial: String, onDismiss: () -> Unit, onSave: (LocalDate, Long, String) -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf(initial) }
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    val minor = MoneyReader.parse(amount)
    EditDialog(stringResource(R.string.product_add_price), onDismiss, { onSave(LocalDate.ofEpochDay(day), minor!!, currency) }, minor != null) {
        MoneyField(stringResource(R.string.product_price), amount, currency, { amount = it }, { currency = it })
        DayField(stringResource(R.string.field_date), LocalDate.ofEpochDay(day), { day = it.toEpochDay() })
    }
}
