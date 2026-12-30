package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.Subcategory

/**
 * What the pictures in a screen say about its category. They never decide alone: a dish is shown by a delivery app, a recipe
 * and a holiday chat. They add their points to those of the text, so that a few words which would not be enough by
 * themselves become clear together with what is shown next to them.
 */
internal object PictureSigns {
    private class Kind(val labels: Set<String>, val least: Int, val signs: List<TextSigns.Sign>)

    private fun sign(subcategory: Subcategory, points: Int) = TextSigns.Sign(subcategory, points)
    private fun sign(category: CatalogCategory, points: Int) = TextSigns.Sign(category, null, points)

    /** Chosen for being hard to mistake: the model sees hands, skin and "products" in nearly every row of icons. */
    private val kinds = listOf(
        Kind(setOf("food", "cuisine", "meal", "fast_food", "pizza", "cake", "bread", "sushi", "vegetable", "fruit"), 85, listOf(sign(CatalogCategory.FOOD, 4))),
        Kind(
            setOf("shoe", "sneakers", "handbag", "dress", "jacket", "jeans", "outerwear", "sunglasses", "jewellery", "necklace", "bracelet", "lipstick", "couch", "chair"), 85,
            listOf(sign(CatalogCategory.SHOPPING, 3)),
        ),
        Kind(
            setOf("beach", "mountain", "skyline", "castle", "ruins", "palace", "temple", "cathedral", "lighthouse", "vacation", "airplane", "airliner"), 85,
            listOf(sign(CatalogCategory.TRAVEL, 2)),
        ),
        Kind(setOf("soccer", "stadium", "rugby", "sports"), 85, listOf(sign(Subcategory.ENTERTAINMENT_SPORT, 3))),
        Kind(setOf("concert", "musical_instrument", "musician", "song", "comics", "fiction", "poster"), 80, listOf(sign(CatalogCategory.ENTERTAINMENT, 2))),
        Kind(setOf("selfie", "smile", "beard", "moustache", "crowd", "team"), 80, listOf(sign(CatalogCategory.SOCIAL, 1))),
    )

    /** [inside] are the labels of the pictures in a screen with how sure the model is, in percent. */
    fun of(inside: List<Pair<String, Int>>): List<TextSigns.Sign> =
        kinds.filter { kind -> inside.any { it.first in kind.labels && it.second >= kind.least } }.flatMap { it.signs }
}
