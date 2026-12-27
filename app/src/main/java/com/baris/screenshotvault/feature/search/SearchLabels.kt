package com.baris.screenshotvault.feature.search

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.baris.screenshotvault.R
import com.baris.screenshotvault.core.designsystem.shown
import com.baris.screenshotvault.core.insight.DocumentType
import com.baris.screenshotvault.core.insight.Spending
import com.baris.screenshotvault.core.text.MatchReason
import com.baris.screenshotvault.core.vision.LabelBook
import com.baris.screenshotvault.feature.category.label
import com.baris.screenshotvault.feature.detail.tagLabelResource

/** Null for an image that is no document. */
@get:StringRes
val DocumentType.label: Int?
    get() = when (this) {
        DocumentType.NONE -> null
        DocumentType.RECEIPT -> R.string.doc_receipt
        DocumentType.INVOICE -> R.string.doc_invoice
        DocumentType.PAYMENT -> R.string.doc_payment
        DocumentType.ORDER -> R.string.doc_order
        DocumentType.WARRANTY -> R.string.doc_warranty
        DocumentType.FLIGHT -> R.string.doc_flight
        DocumentType.HOTEL -> R.string.doc_hotel
        DocumentType.TRANSPORT -> R.string.doc_transport
        DocumentType.EVENT -> R.string.doc_event
        DocumentType.APPOINTMENT -> R.string.doc_appointment
        DocumentType.PRESCRIPTION -> R.string.doc_prescription
        DocumentType.HEALTH -> R.string.doc_health
        DocumentType.IDENTITY -> R.string.doc_identity
    }


/** A reason in words, or null if this version has no name for it. */
@Composable
fun MatchReason.shown(): String? = when (this) {
    is MatchReason.OwnTag -> stringResource(R.string.reason_tag, name)
    is MatchReason.Tag -> tagLabelResource(key)?.let { stringResource(R.string.reason_tag, stringResource(it)) }
    is MatchReason.InCategory -> stringResource(R.string.reason_category, stringResource(category.label))
    is MatchReason.InSubcategory -> stringResource(R.string.reason_category, stringResource(subcategory.label))
    is MatchReason.Document -> type.label?.let { stringResource(R.string.reason_document, stringResource(it)) }
    is MatchReason.Seen -> {
        val language = LocalConfiguration.current.locales[0].language.let { if (it == "in") "id" else it }
        LabelBook.entryFor(label)?.let { stringResource(R.string.reason_seen, it.name(language)) }
    }
    is MatchReason.On -> stringResource(R.string.reason_date, day.shown())
    MatchReason.InText -> stringResource(R.string.reason_text)
}

@get:StringRes
val Spending.label: Int
    get() = when (this) {
        Spending.GROCERIES -> R.string.spend_groceries
        Spending.DINING -> R.string.spend_dining
        Spending.TRANSPORT -> R.string.spend_transport
        Spending.BILLS -> R.string.spend_bills
        Spending.HEALTH -> R.string.spend_health
        Spending.CLOTHING -> R.string.spend_clothing
        Spending.ELECTRONICS -> R.string.spend_electronics
        Spending.HOME -> R.string.spend_home
        Spending.TRAVEL -> R.string.spend_travel
        Spending.LEISURE -> R.string.spend_leisure
        Spending.EDUCATION -> R.string.spend_education
        Spending.OTHER -> R.string.spend_other
    }
