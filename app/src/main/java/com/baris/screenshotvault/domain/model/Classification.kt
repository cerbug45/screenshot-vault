package com.baris.screenshotvault.domain.model

/** What is known about one image. A null [category] means unclassified. */
data class Classification(
    val category: CatalogCategory? = null,
    val subcategory: Subcategory? = null,
    val format: ContentFormat = ContentFormat.UNKNOWN,
) {
    init {
        require(subcategory == null || subcategory.category == category) { "Subcategory belongs to another category" }
    }
}
