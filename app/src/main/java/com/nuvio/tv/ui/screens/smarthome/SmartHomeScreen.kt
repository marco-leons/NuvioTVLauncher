package com.nuvio.tv.ui.screens.smarthome

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.cameras.Camera
import com.nuvio.tv.cameras.Cameras
import com.nuvio.tv.core.launcher.ButtonMapperExtraActions
import com.nuvio.tv.core.smarthome.AlertBook
import com.nuvio.tv.core.smarthome.AlertTopic
import com.nuvio.tv.core.smarthome.HomeAlert
import com.nuvio.tv.core.smarthome.HomeAlerts
import com.nuvio.tv.mobile.MobileCamerasDialog
import com.nuvio.tv.mobile.besideMenuPill
import com.nuvio.tv.mobile.rememberIsMobileView
import com.nuvio.tv.ui.components.NUVIO_TAB_LIFT_ROOM
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioGroupHeading
import com.nuvio.tv.ui.components.NuvioRowCard
import com.nuvio.tv.ui.components.NuvioSectionHeading
import com.nuvio.tv.ui.components.menuReturn
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.today.Line
import com.nuvio.tv.ui.screens.today.SmallLine
import com.nuvio.tv.ui.screens.today.TodayPanel
import com.nuvio.tv.ui.screens.today.clock
import com.nuvio.tv.ui.screens.today.dayName
import com.nuvio.tv.ui.theme.NuvioTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the page's buttons do. */
internal class SmartHomeActions(
    val onGoogleHome: () -> Unit = {},
    val onCameras: () -> Unit = {},
    val onAddTopic: () -> Unit = {},
    val onTopic: (AlertTopic) -> Unit = {},
    val onAlert: (HomeAlert) -> Unit = {},
    val onClear: () -> Unit = {}
)

/** Google TV's own Google Home panel, or else the Google Home app: a phone has that one. */
private fun googleHome(context: Context): Intent? = ButtonMapperExtraActions.googleHomeIntent(context)
    ?: runCatching { context.packageManager.getLaunchIntentForPackage("com.google.android.apps.chromecast.app") }.getOrNull()

/** Google Home, the cameras, and the alerts other devices send to this TV. */
@Composable
internal fun SmartHomeScreen() {
    val context = LocalContext.current
    val book by remember { HomeAlerts.book(context) }.collectAsState()
    val cameras by Cameras.saved.collectAsState()
    val home = remember { googleHome(context) }
    var showCameras by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var topic by remember { mutableStateOf<String?>(null) }
    var alert by remember { mutableStateOf<HomeAlert?>(null) }
    LaunchedEffect(Unit) { Cameras.load(context) }
    val failed = stringResource(R.string.smart_google_home_failed)
    SmartHomeContent(
        home != null, cameras, book,
        SmartHomeActions(
            onGoogleHome = { runCatching { context.startActivity(home) }.onFailure { Toast.makeText(context, failed, Toast.LENGTH_SHORT).show() } },
            onCameras = { showCameras = true }, onAddTopic = { adding = true }, onTopic = { topic = it.link }, onAlert = { alert = it },
            onClear = { HomeAlerts.update(context) { it.copy(alerts = emptyList()) } }
        )
    )
    if (showCameras) MobileCamerasDialog { showCameras = false }
    if (adding) AddTopicDialog(onAdd = { new -> HomeAlerts.update(context) { it.with(new) } }, onDismiss = { adding = false })
    book.topics.firstOrNull { it.link == topic }?.let { TopicDialog(it, cameras) { topic = null } }
    alert?.let { one -> AlertDialog(one, cameras.firstOrNull { camera -> camera.link == book.topics.firstOrNull { it.link == one.topic }?.camera }) { alert = null } }
}

@Composable
internal fun SmartHomeContent(hasGoogleHome: Boolean, cameras: List<Camera>, book: AlertBook, actions: SmartHomeActions) {
    val upright = rememberIsMobileView()
    val edge = if (upright) NuvioTheme.spacing.lg else NuvioTheme.spacing.xl
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(start) }
    Column(Modifier.fillMaxSize().menuReturn().padding(start = edge, end = edge, top = edge)) {
        NuvioSectionHeading(stringResource(R.string.experimental_smart_home), Modifier.besideMenuPill(edge).padding(horizontal = NUVIO_TAB_LIFT_ROOM))
        LazyColumn(
            Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
            contentPadding = PaddingValues(start = NUVIO_TAB_LIFT_ROOM, end = NUVIO_TAB_LIFT_ROOM, top = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.xxxl)
        ) {
            item {
                val googleHome: @Composable (Modifier) -> Unit = { modifier ->
                    if (hasGoogleHome) Entry(
                        Icons.Filled.Lightbulb, stringResource(R.string.quick_settings_google_home), stringResource(R.string.smart_google_home_sub), modifier.focusRequester(start), actions.onGoogleHome
                    ) else TodayPanel(stringResource(R.string.quick_settings_google_home), modifier) { SmallLine(stringResource(R.string.smart_google_home_missing), lines = 3) }
                }
                val own: @Composable (Modifier) -> Unit = { modifier ->
                    Entry(
                        Icons.Filled.Videocam, stringResource(R.string.cameras_title),
                        if (cameras.isEmpty()) stringResource(R.string.smart_cameras_none) else pluralStringResource(R.plurals.smart_cameras_count, cameras.size, cameras.size),
                        if (hasGoogleHome) modifier else modifier.focusRequester(start), actions.onCameras
                    )
                }
                if (upright) Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)) {
                    googleHome(Modifier.fillMaxWidth())
                    own(Modifier.fillMaxWidth())
                } else Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)) {
                    googleHome(Modifier.weight(1f).fillMaxHeight())
                    own(Modifier.weight(1f).fillMaxHeight())
                }
            }
            item { NuvioGroupHeading(stringResource(R.string.smart_alerts)) }
            if (book.topics.isEmpty()) item { SmallLine(stringResource(R.string.smart_alerts_about), lines = 4) }
            items(book.topics, key = { "topic " + it.link }) { topic ->
                val camera = cameras.firstOrNull { it.link == topic.camera }
                Entry(
                    Icons.Filled.Notifications, topic.name,
                    listOfNotNull(topic.server.substringAfter("://"), camera?.let { stringResource(R.string.smart_topic_opens, it.name) }).joinToString(" · "), Modifier.fillMaxWidth()
                ) { actions.onTopic(topic) }
            }
            item { NuvioActionButton(stringResource(R.string.smart_topic_add), actions.onAddTopic, icon = Icons.Filled.Add) }
            if (book.topics.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { NuvioGroupHeading(stringResource(R.string.smart_alerts_recent)) }
                        if (book.alerts.isNotEmpty()) NuvioActionButton(stringResource(R.string.notifications_clear_all), actions.onClear, compact = true)
                    }
                }
                if (book.alerts.isEmpty()) item { SmallLine(stringResource(R.string.smart_alerts_none)) }
                items(book.alerts, key = { it.id }) { AlertRow(it) { actions.onAlert(it) } }
            }
        }
    }
}

/** A row or tile that opens something. */
@Composable
private fun Entry(icon: ImageVector, title: String, about: String, modifier: Modifier, onClick: () -> Unit) = NuvioRowCard(onClick, modifier) {
    Row(
        Modifier.fillMaxWidth().padding(NuvioTheme.spacing.lg), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
    ) {
        Icon(icon, contentDescription = null, tint = NuvioTheme.colors.Secondary, modifier = Modifier.size(NuvioTheme.spacing.xxl))
        Column(Modifier.weight(1f)) {
            Line(title, style = MaterialTheme.typography.titleMedium)
            SmallLine(about, lines = 2)
        }
    }
}

@Composable
private fun AlertRow(alert: HomeAlert, onClick: () -> Unit) = NuvioRowCard(onClick, Modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().padding(NuvioTheme.spacing.md), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        Column(Modifier.weight(1f)) {
            Line(alert.title.ifBlank { alert.text }, style = MaterialTheme.typography.titleSmall)
            if (alert.title.isNotBlank()) SmallLine(alert.text)
        }
        SmallLine(whenOf(alert))
    }
}

/** "Today · 14:30". */
@Composable
internal fun whenOf(alert: HomeAlert): String {
    val at = Instant.ofEpochSecond(alert.at)
    return dayName(at.atZone(ZoneId.systemDefault()).toLocalDate(), LocalDate.now()) + " · " + clock(at)
}
