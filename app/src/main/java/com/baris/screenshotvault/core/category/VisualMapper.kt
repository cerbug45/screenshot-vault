package com.baris.screenshotvault.core.category

import com.baris.screenshotvault.domain.model.Subcategory
import com.baris.screenshotvault.domain.model.TagKind

/** Marks the tags that come from looking at the image, so they are never mixed up with tags from its text. */
const val VISUAL_TAG_PREFIX = "visual_"

/**
 * What this app understands of the model's labels. [labels] are the model's own words in one spelling. A concept
 * without a [subcategory] only becomes a tag: a picture of paper does not say which kind of document it is.
 * [key] is stored in the database and backups: never rename it.
 */
enum class VisualConcept(val key: String, val subcategory: Subcategory?, val labels: Set<String>) {
    FOOD(
        "visual_food", Subcategory.FOOD_FOOD_PHOTO,
        setOf(
            "food", "fast_food", "cuisine", "meal", "pizza", "sushi", "bread", "cake", "pie", "fruit", "vegetable",
            "lunch", "supper", "cheeseburger", "hot_dog", "cookie", "pho", "bento", "gelato", "couscous", "pasteles",
            "coffee", "cappuccino", "juice", "cola", "icing", "wine", "eating",
        ),
    ),
    SELFIE("visual_selfie", Subcategory.PEOPLE_PETS_SELFIE, setOf("selfie")),
    PERSON("visual_person", Subcategory.PEOPLE_PETS_PEOPLE, setOf("person", "smile", "crowd", "baby", "grandparent", "team")),
    CAT("visual_cat", Subcategory.PEOPLE_PETS_PET, setOf("cat", "himalayan", "ragdoll", "pixie_bob", "sphynx")),
    DOG("visual_dog", Subcategory.PEOPLE_PETS_PET, setOf("dog", "shetland_sheepdog", "dalmatian", "basset_hound", "cairn_terrier", "shikoku", "boxer", "cavalier")),
    PET("visual_pet", Subcategory.PEOPLE_PETS_PET, setOf("pet")),
    ANIMAL(
        "visual_animal", Subcategory.NATURE_ANIMAL,
        setOf(
            "bird", "bear", "horse", "duck", "turtle", "butterfly", "insect", "penguin", "cattle", "crocodile",
            "waterfowl", "bull", "herd", "seal", "gerbil",
        ),
    ),
    LANDSCAPE(
        "visual_landscape", Subcategory.NATURE_LANDSCAPE,
        setOf(
            "mountain", "beach", "lake", "forest", "sunset", "river", "waterfall", "desert", "glacier", "canyon",
            "field", "cliff", "jungle", "volcano", "aurora", "rainbow", "dune", "prairie", "iceberg", "reef", "swamp",
        ),
    ),
    PLANT("visual_plant", Subcategory.NATURE_PLANT, setOf("plant", "flower", "petal", "garden", "flora")),
    CELEBRATION(
        "visual_celebration", Subcategory.PEOPLE_PETS_EVENT,
        setOf("bride", "groom", "marriage", "party", "balloon", "fireworks", "christmas", "santa_claus", "graduation", "mortarboard"),
    ),

    /** Places people travel to. Ordinary houses and towers are only a [BUILDING]. */
    LANDMARK(
        "visual_landmark", Subcategory.TRAVEL_PLACE,
        setOf("castle", "palace", "ruins", "monument", "temple", "cathedral", "mosque", "church", "skyline", "lighthouse", "museum"),
    ),
    SPORT(
        "visual_sport", Subcategory.ENTERTAINMENT_SPORT,
        setOf("soccer", "stadium", "sports", "rugby", "softball", "badminton", "marathon", "archery", "gymnastics", "polo", "surfing", "skiing", "snowboarding"),
    ),
    MUSIC("visual_music", Subcategory.ENTERTAINMENT_MUSIC, setOf("concert", "singer", "musician", "deejay", "piano", "musical_instrument")),
    BOARD("visual_board", Subcategory.WORK_EDUCATION_LECTURE_NOTE, setOf("whiteboard", "blackboard")),
    RECEIPT("visual_receipt", Subcategory.RECEIPTS_MARKET_RECEIPT, setOf("receipt")),
    IDENTITY("visual_identity", Subcategory.DOCUMENTS_IDENTITY, setOf("passport")),
    DOCUMENT("visual_document", null, setOf("receipt", "paper", "passport", "newspaper", "menu")),

    // Things are tagged only: a picture of a shoe can be a purchase, a wish or a memory.
    PRODUCT(
        "visual_product", null,
        setOf(
            "product", "shoe", "sneakers", "handbag", "bag", "dress", "jacket", "jeans", "sunglasses", "glasses", "toy",
            "jewellery", "necklace", "bracelet", "ring", "lipstick", "mobile_phone", "computer", "television", "hat",
        ),
    ),
    VEHICLE(
        "visual_vehicle", null,
        setOf("vehicle", "car", "bus", "van", "motorcycle", "bicycle", "train", "airplane", "airliner", "boat", "tractor"),
    ),
    BUILDING(
        "visual_building", null,
        setOf(
            "building", "skyscraper", "skyline", "tower", "mosque", "church", "cathedral", "castle", "palace", "temple",
            "monument", "bridge", "stadium",
        ),
    ),
}

data class VisualFinding(
    /** Concepts seen clearly enough to tag, most confident first. */
    val tags: List<AutoTag>,
    /** Null when nothing is clear enough, or two categories are about equally likely. */
    val subcategory: Subcategory?,
    val confidence: Float?,
    /** How sure the model is that this is a picture of a screen; 0 if it does not say so. */
    val screenshot: Float = 0f,
)

object VisualMapper {
    /** Raise this whenever results can change, so that stored images are looked at again. */
    const val VERSION = 4

    private const val SCREENSHOT_LABEL = "screenshot"

    // Chosen to be cautious; they have not been calibrated against a labelled set of images.
    const val SCREENSHOT_MIN = 0.80f
    const val TAG_MIN = 0.70f
    const val CATEGORY_MIN = 0.80f
    const val CATEGORY_MARGIN = 0.10f
    private const val SUPPORT_MIN = 0.60f
    private const val SUPPORT = 0.5f

    /** [labels] are pairs of label and confidence, from any number of tiles. */
    fun map(labels: List<Pair<String, Float>>): VisualFinding = find(labels).copy(
        screenshot = labels.filter { it.first == SCREENSHOT_LABEL }.maxOfOrNull { it.second } ?: 0f,
    )

    /**
     * How sure two labels of one concept make each other: beach and lake at 0.75 are more than either alone. They are not
     * independent, so the second only counts for a part, and only a different one counts at all.
     */
    private fun together(labels: List<Pair<String, Float>>): Float {
        val sure = labels.groupBy({ it.first }, { it.second }).values.map { it.max() }.sortedDescending()
        val first = sure.firstOrNull() ?: return 0f
        val second = sure.getOrNull(1)?.takeIf { it >= SUPPORT_MIN } ?: return first
        return first + (1 - first) * second * SUPPORT
    }

    private fun find(labels: List<Pair<String, Float>>): VisualFinding {
        val seen = VisualConcept.entries.mapNotNull { concept ->
            val best = together(labels.filter { it.first in concept.labels })
            if (best < TAG_MIN) null else concept to best
        }.sortedByDescending { it.second }
        val tags = seen.map { AutoTag(it.first.key, TagKind.TOPIC, it.second) }

        val candidates = seen.filter { it.first.subcategory != null }
        val top = candidates.firstOrNull() ?: return VisualFinding(tags, null, null)
        val category = top.first.subcategory!!.category
        val rival = candidates.firstOrNull { it.first.subcategory!!.category != category }?.second ?: 0f
        if (top.second < CATEGORY_MIN || top.second - rival < CATEGORY_MARGIN) return VisualFinding(tags, null, null)
        // Within the category the more telling concept wins: a selfie is also a person, a cat is also a pet.
        val specific = listOf(VisualConcept.CELEBRATION, VisualConcept.SELFIE, VisualConcept.CAT, VisualConcept.DOG)
        val chosen = candidates.firstOrNull {
            it.first in specific && it.first.subcategory!!.category == category && it.second >= CATEGORY_MIN
        } ?: top
        return VisualFinding(tags, chosen.first.subcategory, top.second)
    }
}
