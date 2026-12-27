package com.baris.screenshotvault.domain.model

/**
 * The built-in subcategories. [id] and [key] are permanent: never renumber, rename or reuse them.
 *
 * The id is the category's id * 100 + a number from 1 to 99, and the key starts with the category's key.
 * New entries go at the end of their group with the next free number. [CatalogCategory.OTHER] has none.
 */
enum class Subcategory(val id: Long, val key: String, val category: CatalogCategory) {
    SHOPPING_PRODUCT(101, "shopping_product", CatalogCategory.SHOPPING),
    SHOPPING_CART_ORDER(102, "shopping_cart_order", CatalogCategory.SHOPPING),
    SHOPPING_SHIPPING(103, "shopping_shipping", CatalogCategory.SHOPPING),
    SHOPPING_COUPON_DEAL(104, "shopping_coupon_deal", CatalogCategory.SHOPPING),
    SHOPPING_WISHLIST(105, "shopping_wishlist", CatalogCategory.SHOPPING),

    RECEIPTS_MARKET_RECEIPT(201, "receipts_market_receipt", CatalogCategory.RECEIPTS),
    RECEIPTS_BILL(202, "receipts_bill", CatalogCategory.RECEIPTS),
    RECEIPTS_SUBSCRIPTION(203, "receipts_subscription", CatalogCategory.RECEIPTS),
    RECEIPTS_WARRANTY(204, "receipts_warranty", CatalogCategory.RECEIPTS),

    TRAVEL_FLIGHT(301, "travel_flight", CatalogCategory.TRAVEL),
    TRAVEL_ACCOMMODATION(302, "travel_accommodation", CatalogCategory.TRAVEL),
    TRAVEL_TICKET_TRANSPORT(303, "travel_ticket_transport", CatalogCategory.TRAVEL),
    TRAVEL_MAP_LOCATION(304, "travel_map_location", CatalogCategory.TRAVEL),
    TRAVEL_PLACE(305, "travel_place", CatalogCategory.TRAVEL),

    FOOD_RECIPE(401, "food_recipe", CatalogCategory.FOOD),
    FOOD_RESTAURANT_MENU(402, "food_restaurant_menu", CatalogCategory.FOOD),
    FOOD_FOOD_PHOTO(403, "food_food_photo", CatalogCategory.FOOD),
    FOOD_DELIVERY_ORDER(404, "food_delivery_order", CatalogCategory.FOOD),

    SOCIAL_POST(501, "social_post", CatalogCategory.SOCIAL),
    SOCIAL_CHAT(502, "social_chat", CatalogCategory.SOCIAL),
    SOCIAL_PROFILE(503, "social_profile", CatalogCategory.SOCIAL),
    SOCIAL_VIDEO(504, "social_video", CatalogCategory.SOCIAL),
    SOCIAL_MEME(505, "social_meme", CatalogCategory.SOCIAL),

    WORK_EDUCATION_MEETING(601, "work_education_meeting", CatalogCategory.WORK_EDUCATION),
    WORK_EDUCATION_LECTURE_NOTE(602, "work_education_lecture_note", CatalogCategory.WORK_EDUCATION),
    WORK_EDUCATION_EXAM_HOMEWORK(603, "work_education_exam_homework", CatalogCategory.WORK_EDUCATION),
    WORK_EDUCATION_PRESENTATION(604, "work_education_presentation", CatalogCategory.WORK_EDUCATION),
    WORK_EDUCATION_CAREER(605, "work_education_career", CatalogCategory.WORK_EDUCATION),

    DOCUMENTS_IDENTITY(701, "documents_identity", CatalogCategory.DOCUMENTS),
    DOCUMENTS_CONTRACT(702, "documents_contract", CatalogCategory.DOCUMENTS),
    DOCUMENTS_OFFICIAL_LETTER(703, "documents_official_letter", CatalogCategory.DOCUMENTS),
    DOCUMENTS_CERTIFICATE(704, "documents_certificate", CatalogCategory.DOCUMENTS),
    DOCUMENTS_FORM(705, "documents_form", CatalogCategory.DOCUMENTS),

    TECHNOLOGY_ERROR_SCREEN(801, "technology_error_screen", CatalogCategory.TECHNOLOGY),
    TECHNOLOGY_CODE(802, "technology_code", CatalogCategory.TECHNOLOGY),
    TECHNOLOGY_SETTINGS(803, "technology_settings", CatalogCategory.TECHNOLOGY),
    TECHNOLOGY_DEVICE(804, "technology_device", CatalogCategory.TECHNOLOGY),
    TECHNOLOGY_APP(805, "technology_app", CatalogCategory.TECHNOLOGY),

    FINANCE_BANK_RECEIPT(1001, "finance_bank_receipt", CatalogCategory.FINANCE),
    FINANCE_CARD(1002, "finance_card", CatalogCategory.FINANCE),
    FINANCE_INVESTMENT(1003, "finance_investment", CatalogCategory.FINANCE),
    FINANCE_CRYPTO(1004, "finance_crypto", CatalogCategory.FINANCE),
    FINANCE_TAX(1005, "finance_tax", CatalogCategory.FINANCE),

    HEALTH_PRESCRIPTION_MEDICATION(1101, "health_prescription_medication", CatalogCategory.HEALTH),
    HEALTH_LAB_RESULT(1102, "health_lab_result", CatalogCategory.HEALTH),
    HEALTH_APPOINTMENT(1103, "health_appointment", CatalogCategory.HEALTH),
    HEALTH_FITNESS(1104, "health_fitness", CatalogCategory.HEALTH),

    PEOPLE_PETS_PEOPLE(1201, "people_pets_people", CatalogCategory.PEOPLE_PETS),
    PEOPLE_PETS_SELFIE(1202, "people_pets_selfie", CatalogCategory.PEOPLE_PETS),
    PEOPLE_PETS_EVENT(1203, "people_pets_event", CatalogCategory.PEOPLE_PETS),
    PEOPLE_PETS_PET(1204, "people_pets_pet", CatalogCategory.PEOPLE_PETS),

    NATURE_LANDSCAPE(1301, "nature_landscape", CatalogCategory.NATURE),
    NATURE_PLANT(1302, "nature_plant", CatalogCategory.NATURE),
    NATURE_ANIMAL(1303, "nature_animal", CatalogCategory.NATURE),

    ENTERTAINMENT_MOVIE_SERIES(1401, "entertainment_movie_series", CatalogCategory.ENTERTAINMENT),
    ENTERTAINMENT_MUSIC(1402, "entertainment_music", CatalogCategory.ENTERTAINMENT),
    ENTERTAINMENT_GAME(1403, "entertainment_game", CatalogCategory.ENTERTAINMENT),
    ENTERTAINMENT_SPORT(1404, "entertainment_sport", CatalogCategory.ENTERTAINMENT),
    ENTERTAINMENT_BOOK(1405, "entertainment_book", CatalogCategory.ENTERTAINMENT),
    ;

    companion object {
        fun fromId(id: Long?): Subcategory? = entries.firstOrNull { it.id == id }
        fun fromKey(key: String?): Subcategory? = entries.firstOrNull { it.key == key }
    }
}
