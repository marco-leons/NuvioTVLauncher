@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.mobile

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.homerows.TvHomeChange
import com.nuvio.tv.core.homerows.TvHomeState
import com.nuvio.tv.core.homerows.toBody
import com.nuvio.tv.core.homerows.tvHomeState
import com.nuvio.tv.core.phonelink.PhoneLinkException
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.NuvioMessage
import com.nuvio.tv.ui.components.NuvioSubTab
import com.nuvio.tv.ui.screens.addon.SortName
import com.nuvio.tv.ui.screens.addon.SortNames
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject

/** The TV's Home as the phone has it: a change shows here at once, goes to the TV, and the TV's answer has the last word. */
internal class TvHomeEditor(private val scope: CoroutineScope, private val request: suspend (String, JsonObject) -> JsonObject) {
    var home by mutableStateOf<TvHomeState?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var moving by mutableStateOf<String?>(null)
        private set
    private var before: TvHomeState? = null
    private val one = Mutex()

    fun load() = ask("home.get", buildJsonObject {})

    fun start(key: String) {
        before = home
        moving = key
    }

    fun moveBy(key: String, step: Int): Int? {
        val now = home ?: return null
        val at = place(now, key)
        val to = at + step
        val rows = now.rows.any { it.key == key }
        if (at < 0 || to !in (if (rows) now.rows.indices else now.apps.indices)) return null
        if (rows && !now.rows[to].canMove) return null
        home = if (rows) now.copy(rows = now.rows.swapped(at, to)) else now.copy(apps = now.apps.swapped(at, to))
        return to
    }

    fun drop() {
        val key = moving ?: return
        val now = home
        moving = null
        if (now == null || now == before) return
        val to = place(now, key)
        change(if (now.rows.any { it.key == key }) TvHomeChange(row = key, to = to) else TvHomeChange(app = key, to = to))
    }

    fun cancel() {
        home = before
        moving = null
    }

    fun turn(key: String) {
        val now = home ?: return
        val on = !(now.rows.firstOrNull { it.key == key } ?: return).on
        home = now.copy(rows = now.rows.map { if (it.key == key) it.copy(on = on) else it })
        change(TvHomeChange(row = key, on = on))
    }

    private var asked = 0

    private fun change(change: TvHomeChange) = ask("home.set", change.toBody())

    private fun ask(type: String, body: JsonObject) {
        val turn = ++asked
        failed = false
        scope.launch {
            try {
                val answer = one.withLock { tvHomeState(request(type, body)) }
                // An older answer, or one that comes while a row is being carried, would jump the list back.
                if (turn == asked && moving == null) home = answer
            } catch (_: PhoneLinkException) {
                failed = true
            } catch (_: IllegalArgumentException) {
                failed = true
            }
        }
    }

    private fun place(now: TvHomeState, key: String): Int =
        now.rows.indexOfFirst { it.key == key }.takeIf { it >= 0 } ?: now.apps.indexOfFirst { it.id == key }

    private fun <T> List<T>.swapped(from: Int, to: Int) = toMutableList().apply { add(to, removeAt(from)) }
}

private enum class TvHomePart(@StringRes val title: Int) { ROWS(R.string.tv_home_rows), APPS(R.string.apps_title) }

/** The TV's Home on the phone: drag its rows, or the apps of its Apps row, and the TV follows. */
@Composable
internal fun MobileTvHome(request: suspend (String, JsonObject) -> JsonObject, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val editor = remember { TvHomeEditor(scope, request) }
    LaunchedEffect(Unit) { editor.load() }
    MobileTouchDialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        TvHomeLayout(editor)
    }
}

@Composable
internal fun TvHomeLayout(editor: TvHomeEditor) {
    var part by remember { mutableStateOf(TvHomePart.ROWS) }
    val home = editor.home
    Column(Modifier.fillMaxSize().background(NuvioTheme.colors.Background).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(end = NuvioTheme.spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            MobileBackButton()
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.tv_home_title), style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.tv_home_subtitle), style = MaterialTheme.typography.bodySmall, color = NuvioTheme.colors.TextSecondary)
            }
        }
        when {
            // A change the TV didn't get is not on the TV, so the list isn't shown as if it were.
            editor.failed -> NuvioMessage(
                null, stringResource(R.string.phone_remote_error_reach), Modifier.fillMaxSize().padding(NuvioTheme.spacing.xl),
                action = stringResource(R.string.action_retry), onAction = { editor.load() }
            )
            home == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            else -> {
                if (home.apps.isNotEmpty()) Row(
                    Modifier.padding(horizontal = NuvioTheme.spacing.lg, vertical = NuvioTheme.spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                ) {
                    TvHomePart.entries.forEach { NuvioSubTab(stringResource(it.title), selected = it == part, onClick = { part = it }) }
                }
                val names = if (part == TvHomePart.ROWS) home.rows.map { SortName(it.key, it.name, it.from, it.on, it.canMove) }
                else home.apps.map { SortName(it.id, it.name) }
                androidx.compose.runtime.key(part) {
                    SortNames(
                        names, editor.moving, onStart = editor::start, onMoveBy = editor::moveBy, onDrop = editor::drop, onCancel = editor::cancel,
                        onToggle = editor::turn,
                        padding = PaddingValues(start = NuvioTheme.spacing.lg, end = NuvioTheme.spacing.lg, top = NuvioTheme.spacing.sm, bottom = NuvioTheme.spacing.xxxl)
                    )
                }
            }
        }
    }
}
