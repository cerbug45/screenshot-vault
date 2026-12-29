package com.baris.screenshotvault.feature.detail

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.baris.screenshotvault.R
import com.baris.screenshotvault.domain.model.CatalogCategory
import com.baris.screenshotvault.domain.model.ImageTag
import com.baris.screenshotvault.domain.model.MAX_TAG_NAME
import com.baris.screenshotvault.feature.category.label

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TagSection(
    tags: List<ImageTag>,
    onAdd: (String) -> Unit,
    onRemove: (Long) -> Unit,
    onRestore: (Long) -> Unit,
) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val (removed, active) = tags.partition { it.isRemoved }
    // A touch on a tag removes it, which happens by mistake too.
    var last by remember { mutableStateOf<ImageTag?>(null) }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        active.forEach { tag ->
            val label = tagLabel(tag)
            InputChip(
                selected = false,
                onClick = { last = tag; onRemove(tag.tagId) },
                label = { Text(label) },
                shape = CircleShape,
                trailingIcon = {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.tag_remove, label), Modifier.size(16.dp))
                },
            )
        }
        AssistChip(
            onClick = { name = ""; adding = true },
            label = { Text(stringResource(R.string.tag_add)) },
            shape = CircleShape,
            leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null, Modifier.size(18.dp)) },
        )
    }
    last?.takeIf { tag -> active.none { it.tagId == tag.tagId } }?.let { tag ->
        TextButton({
            // A tag of the app stays on the list of removed ones; one of the user's own is simply gone.
            if (removed.any { it.tagId == tag.tagId }) onRestore(tag.tagId) else tag.customName?.let(onAdd)
            last = null
        }) { Text(stringResource(R.string.tag_undo, tagLabel(tag))) }
    }

    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.tag_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(MAX_TAG_NAME) },
                        label = { Text(stringResource(R.string.tag_name)) },
                        singleLine = true,
                    )
                    if (removed.isNotEmpty()) {
                        Text(stringResource(R.string.tag_removed_title))
                        FlowRow(Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            removed.forEach { tag ->
                                AssistChip(
                                    onClick = { onRestore(tag.tagId); adding = false },
                                    label = { Text(tagLabel(tag)) },
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onAdd(name); adding = false }, enabled = name.isNotBlank()) {
                    Text(stringResource(R.string.tag_add))
                }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** A key this version does not know, for example from a newer backup, is shown as such. */
@Composable
private fun tagLabel(tag: ImageTag): String {
    tag.customName?.let { return it }
    val key = tag.key.orEmpty()
    val resource = tagLabelResource(key)
    return if (resource != null) stringResource(resource) else stringResource(R.string.tag_unknown, key)
}

/** The name of a built-in tag, or null if this version does not know it. Search understands the same names. */
@StringRes
internal fun tagLabelResource(key: String): Int? = when (key) {
    "visual_food" -> R.string.tag_visual_food
    "visual_selfie" -> R.string.tag_visual_selfie
    "visual_person" -> R.string.tag_visual_person
    "visual_cat" -> R.string.tag_visual_cat
    "visual_dog" -> R.string.tag_visual_dog
    "visual_pet" -> R.string.tag_visual_pet
    "visual_animal" -> R.string.tag_visual_animal
    "visual_landscape" -> R.string.tag_visual_landscape
    "visual_plant" -> R.string.tag_visual_plant
    "visual_document" -> R.string.tag_visual_document
    "visual_receipt" -> R.string.tag_visual_receipt
    "visual_identity" -> R.string.tag_visual_identity
    "visual_product" -> R.string.tag_visual_product
    "visual_vehicle" -> R.string.tag_visual_vehicle
    "visual_building" -> R.string.tag_visual_building
    "visual_celebration" -> R.string.tag_visual_celebration
    "visual_landmark" -> R.string.tag_visual_landmark
    "visual_sport" -> R.string.tag_visual_sport
    "visual_music" -> R.string.tag_visual_music
    "visual_board" -> R.string.tag_visual_board
    "has_link" -> R.string.tag_has_link
    "has_email" -> R.string.tag_has_email
    "has_iban" -> R.string.tag_has_iban
    "has_phone" -> R.string.tag_has_phone
    "has_amount" -> R.string.tag_has_amount
    "has_date" -> R.string.tag_has_date
    else -> if (key.startsWith("topic_")) CatalogCategory.fromKey(key.removePrefix("topic_"))?.label else null
}
