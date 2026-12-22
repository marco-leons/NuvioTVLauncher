@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.settings.sharing.SharingCatalog
import com.nuvio.tv.settings.sharing.SharingCategory
import com.nuvio.tv.settings.sharing.SharingCopyPreview
import com.nuvio.tv.settings.sharing.SharingField
import com.nuvio.tv.settings.sharing.SharingPolicy
import com.nuvio.tv.settings.sharing.SharingStrings
import com.nuvio.tv.settings.sharing.SharingViewModel
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme

/**
 * Account & Profiles › Copy Profiles: pick the profiles and settings, check them, then copy. Back goes back a
 * step and [onClose] returns to the page.
 */
@Composable
internal fun CopySettingsSteps(vm: SharingViewModel, initialTarget: Int?, initialFocusRequester: FocusRequester?, onClose: () -> Unit) {
    val context = LocalContext.current
    val profiles by vm.profileList.collectAsState()
    val busy by vm.busy.collectAsState()
    var source by remember { mutableIntStateOf(1) }
    var targets by remember { mutableStateOf(setOfNotNull(initialTarget?.takeIf { it != 1 })) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var openCategories by remember { mutableStateOf(setOf<SharingCategory>()) }
    var preview by remember { mutableStateOf<SharingCopyPreview?>(null) }
    var picker by remember { mutableStateOf<CopyPicker?>(null) }
    val first = remember { FocusRequester() }
    val firstRow = Modifier.focusRequester(first).let { if (initialFocusRequester != null) it.focusRequester(initialFocusRequester) else it }

    LaunchedEffect(preview != null) { first.requestFocusAfterFrames() }
    BackHandler(enabled = !busy) { if (preview != null) preview = null else onClose() }

    fun label(f: SharingField) = context.getString(SharingStrings.label(f))
    fun categoryTitle(c: SharingCategory) = context.getString(SharingStrings.category(c))
    fun count(n: Int) = context.resources.getQuantityString(R.plurals.sharing_settings_count, n, n)
    val indent = Modifier.padding(start = NuvioTheme.spacing.lg)

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        SettingsDetailHeader(
            title = stringResource(if (preview == null) R.string.sharing_copy_profiles_title else R.string.sharing_review_title),
            subtitle = stringResource(R.string.sharing_copy_subtitle)
        )
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = NuvioTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
        ) {
            val review = preview
            if (review != null) {
                item(key = "summary") {
                    SettingsActionRow(context.getString(R.string.sharing_copy_direction, review.source.name, review.targets.joinToString { it.name }),
                        count(review.fields.size) + ". " + context.getString(R.string.sharing_copy_review_note), onClick = {}, modifier = firstRow)
                }
                items(review.fields, key = { "review_" + it.id }) { f -> SettingsActionRow(label(f), categoryTitle(f.category), onClick = {}, modifier = indent) }
                item(key = "apply") {
                    SettingsActionRow(context.getString(R.string.sharing_apply_copy), null, onClick = { vm.run { apply(review) }; onClose() }, enabled = !busy)
                }
                return@LazyColumn
            }
            item(key = "from") {
                SettingsActionRow(context.getString(R.string.sharing_copy_from), null, value = profiles.firstOrNull { it.id == source }?.name ?: context.getString(R.string.sharing_main_profile),
                    onClick = { picker = CopyPicker.SOURCE }, modifier = firstRow)
            }
            item(key = "to") {
                SettingsActionRow(context.getString(R.string.sharing_copy_to), null, value = profiles.filter { it.id in targets }.joinToString { it.name }.ifEmpty { context.getString(R.string.sharing_choose_profiles) },
                    onClick = { picker = CopyPicker.TARGETS })
            }
            item(key = "copy_label") { SettingsSectionLabel(context.getString(R.string.sharing_copy_choose_label)) }
            for ((category, fields) in copyable) {
                val isOpen = category in openCategories
                item(key = "copy_cat_" + category.name) {
                    SettingsExpandRow(categoryTitle(category), context.getString(R.string.sharing_selected_count, fields.count { it.id in selected }), isOpen,
                        onClick = { openCategories = if (isOpen) openCategories - category else openCategories + category })
                }
                if (isOpen) items(fields, key = { "copy_" + it.id }) { f ->
                    SettingsToggleRow(label(f), context.getString(SharingStrings.section(f.section)), f.id in selected,
                        { selected = if (f.id in selected) selected - f.id else selected + f.id }, modifier = indent, enabled = !busy)
                }
            }
            item(key = "review") {
                SettingsActionRow(context.getString(R.string.sharing_review_title), count(selected.size),
                    onClick = { vm.run(mutates = false) { preview = copier.preview(source, targets, selected.mapNotNull(SharingCatalog.byId::get), SharingPolicy.current) } },
                    enabled = !busy && selected.isNotEmpty() && targets.isNotEmpty())
            }
        }
    }

    when (picker) {
        CopyPicker.SOURCE -> SettingsSingleChoiceDialog(context.getString(R.string.sharing_copy_from), options = profiles.map { SettingsPickerOption(it.id, it.name) }, selectedValue = source,
            onOptionSelected = { source = it; targets = targets - it; picker = null }, onDismiss = { picker = null })
        CopyPicker.TARGETS -> SettingsMultiChoiceDialog(context.getString(R.string.sharing_copy_to), profiles.filter { it.id != source }.map { SettingsPickerOption(it.id, it.name) }, targets.toList(),
            { targets = it.toSet(); picker = null }, { picker = null })
        null -> Unit
    }
}

private enum class CopyPicker { SOURCE, TARGETS }

/** The settings that can be copied, by category in the categories' own order. */
private val copyable: Map<SharingCategory, List<SharingField>> by lazy {
    SharingCatalog.fields.filter { it.canCopy }.groupBy { it.category }.toSortedMap()
}
