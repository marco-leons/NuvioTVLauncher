package com.nuvio.tv.ui.screens.today

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.core.today.HouseList
import com.nuvio.tv.core.today.HouseLists
import com.nuvio.tv.core.today.ListChange
import com.nuvio.tv.core.today.TodoistTask
import com.nuvio.tv.livetv.ui.LiveTextField
import com.nuvio.tv.mobile.touchHint
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioRowCard
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.components.TabLine
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.LocalDate

/** The family's shopping and chores, and the profile's own Todoist tasks. OK ticks one off. */
@Composable
internal fun ListsTab(state: TodayState, today: LocalDate, onChange: (ListChange) -> Unit, onFinish: (TodoistTask) -> Unit, onAgain: () -> Unit) {
    var name by rememberSaveable { mutableStateOf<String?>(HouseList.SHOPPING.name) }
    val list = HouseList.entries.firstOrNull { it.name == name }.let { if (it == null && !state.hasTodoist) HouseList.SHOPPING else it }
    Column(Modifier.fillMaxSize()) {
        TabLine {
            LazyRow(
                Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = NUVIO_TAB_LIFT_ROOM, vertical = NuvioTheme.spacing.md),
                horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically
            ) {
                items(HouseList.entries) { NuvioSubTab(stringResource(listName(it)), it == list, { name = it.name }) }
                if (state.hasTodoist) item { NuvioSubTab(stringResource(R.string.today_todoist), list == null, { name = null }) }
                if (state.listsOn != null && list != null) item { SmallLine(stringResource(R.string.today_list_on, state.listsOn)) }
            }
        }
        if (list == null) LookedPage(state.tasks, onAgain) { Tasks(it, today, onFinish) }
        else if (state.listsOn != null && state.lists.failed) NuvioMessage(
            stringResource(R.string.today_list_unreachable, state.listsOn), stringResource(R.string.today_list_unreachable_sub), Modifier.fillMaxSize()
        ) else LookedPage(state.lists, onAgain) { Items(it, list, onChange) }
    }
}

@Composable
private fun Items(lists: HouseLists, list: HouseList, onChange: (ListChange) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    val items = lists[list]
    if (items.isEmpty()) NuvioMessage(
        stringResource(R.string.today_list_empty), stringResource(touchHint(R.string.today_list_empty_tv, R.string.today_list_empty_phone)),
        Modifier.fillMaxSize().padding(horizontal = NuvioTheme.spacing.xl), action = stringResource(R.string.today_list_add), onAction = { adding = true }
    ) else LazyColumn(
        Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
        contentPadding = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.xs, bottom = NuvioTheme.spacing.xxxl)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                NuvioActionButton(stringResource(R.string.today_list_add), { adding = true }, icon = Icons.Filled.Add)
                if (items.any { it.done }) NuvioActionButton(stringResource(R.string.today_list_clear), { onChange(ListChange(list.name, clear = true)) })
            }
        }
        // In place, so the highlight stays on what was just ticked off.
        items(items, key = { it.id }) { item -> TickRow(item.text, null, item.done, { onChange(ListChange(list.name, tick = item.id, done = !item.done)) }) }
    }
    if (adding) AddDialog(list, onAdd = { onChange(ListChange(list.name, add = it)) }, onDismiss = { adding = false })
}

@Composable
private fun Tasks(tasks: List<TodoistTask>, today: LocalDate, onFinish: (TodoistTask) -> Unit) {
    if (tasks.isEmpty()) NuvioMessage(stringResource(R.string.today_tasks_none), null, Modifier.fillMaxSize())
    else LazyColumn(
        Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
        contentPadding = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.xs, bottom = NuvioTheme.spacing.xxxl)
    ) {
        items(tasks, key = { it.id }) { task ->
            TickRow(task.title, task.due?.takeIf { it < today }?.let { stringResource(R.string.today_task_overdue, dayName(it, today)) }, done = false, { onFinish(task) })
        }
    }
}

/** Something to do or buy. */
@Composable
private fun TickRow(text: String, about: String?, done: Boolean, onClick: () -> Unit) = NuvioRowCard(onClick, Modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().padding(NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        Icon(
            if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, stringResource(if (done) R.string.today_list_done else R.string.today_list_open),
            tint = if (done) NuvioTheme.colors.Secondary else NuvioTheme.colors.TextSecondary, modifier = Modifier.size(NuvioTheme.spacing.xl)
        )
        Column(Modifier.weight(1f)) {
            Line(
                text, style = MaterialTheme.typography.titleMedium.copy(textDecoration = if (done) TextDecoration.LineThrough else null),
                color = if (done) NuvioTheme.colors.TextTertiary else NuvioTheme.colors.TextPrimary, lines = 2
            )
            if (about != null) SmallLine(about)
        }
    }
}

/** Adds one thing after another, until it is closed. */
@Composable
private fun AddDialog(list: HouseList, onAdd: (String) -> Unit, onDismiss: () -> Unit) =
    NuvioDialog(onDismiss, stringResource(R.string.today_list_add_title, stringResource(listName(list))), suppressFirstKeyUp = false) { AddForm(list, onAdd, onDismiss) }

/** What is in [AddDialog]. */
@Composable
internal fun AddForm(list: HouseList, onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(first) }
    var text by remember { mutableStateOf("") }
    val add = { if (text.isNotBlank()) onAdd(text); text = "" }
    LiveTextField(
        text, { text = it }, stringResource(if (list == HouseList.SHOPPING) R.string.today_list_add_hint else R.string.today_list_chore_hint), first, onDone = add
    )
    Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
        NuvioActionButton(stringResource(R.string.today_list_add), add, primary = true)
        NuvioActionButton(stringResource(R.string.today_list_done), onDismiss)
    }
}

@StringRes
internal fun listName(list: HouseList): Int = if (list == HouseList.SHOPPING) R.string.today_shopping else R.string.today_chores
