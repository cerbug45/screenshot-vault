package com.baris.screenshotvault.domain.model

/** What a tag describes. Stored by name: never rename. */
enum class TagKind { TOPIC, ATTRIBUTE }

/** Who put a tag on an image. Stored by name: never rename. */
enum class TagSource { AUTO, USER }

/** Longest name the user can give a tag. */
const val MAX_TAG_NAME = 50

/** One tag on one image. A built-in tag has a [key], a tag made by the user a [customName]. */
data class ImageTag(val tagId: Long, val key: String?, val customName: String?, val source: TagSource, val isRemoved: Boolean)
