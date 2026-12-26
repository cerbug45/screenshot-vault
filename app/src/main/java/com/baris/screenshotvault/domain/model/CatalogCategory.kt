package com.baris.screenshotvault.domain.model

/**
 * The built-in catalog of main categories. [id] and [key] are permanent: never renumber, rename or reuse them.
 * Built-in ids stay within [BUILT_IN_IDS]; higher ids are left free for categories made by the user.
 *
 * The database holds a row for every entry and stored values are read with this catalog. Ids 1-9 are the same
 * categories as in [Category], the ones that can be chosen, filtered by and classified.
 *
 * [sortOrder] is for display only and may change; it is never stored. [OTHER] is always last. A screenshot that
 * matches nothing has a null category, which is not the same as [OTHER].
 */
enum class CatalogCategory(val id: Long, val key: String, val sortOrder: Int) {
    SHOPPING(1, "shopping", 10),
    RECEIPTS(2, "receipts", 20),
    TRAVEL(3, "travel", 30),
    FOOD(4, "food", 40),
    SOCIAL(5, "social", 50),
    WORK_EDUCATION(6, "work_education", 60),
    DOCUMENTS(7, "documents", 70),
    TECHNOLOGY(8, "technology", 80),
    OTHER(9, "other", Int.MAX_VALUE),
    FINANCE(10, "finance", 90),
    HEALTH(11, "health", 100),
    PEOPLE_PETS(12, "people_pets", 110),
    NATURE(13, "nature", 120),
    ENTERTAINMENT(14, "entertainment", 130),
    ;

    val subcategories: List<Subcategory> get() = Subcategory.entries.filter { it.category == this }

    companion object {
        val BUILT_IN_IDS = 1L..999L

        /** In display order. */
        val sorted: List<CatalogCategory> get() = entries.sortedBy { it.sortOrder }

        fun fromId(id: Long?): CatalogCategory? = entries.firstOrNull { it.id == id }
        fun fromKey(key: String?): CatalogCategory? = entries.firstOrNull { it.key == key }
    }
}
