package com.baris.screenshotvault.domain.model

/**
 * The categories that can be chosen and filtered by. Stored values and backups use
 * [CatalogCategory]. Do not add the other catalog entries here until that step is approved.
 *
 * [id] and [key] are stored in the database: never renumber or rename them.
 */
enum class Category(val id: Long, val key: String) {
    SHOPPING(1, "shopping"),
    RECEIPTS(2, "receipts"),
    TRAVEL(3, "travel"),
    FOOD(4, "food"),
    SOCIAL(5, "social"),
    WORK_EDUCATION(6, "work_education"),
    DOCUMENTS(7, "documents"),
    TECHNOLOGY(8, "technology"),
    OTHER(9, "other"),
    ;

    val catalog: CatalogCategory get() = CatalogCategory.entries.first { it.id == id }

    companion object {
        fun fromId(id: Long?): Category? = entries.firstOrNull { it.id == id }
        fun fromKey(key: String?): Category? = entries.firstOrNull { it.key == key }
    }
}
