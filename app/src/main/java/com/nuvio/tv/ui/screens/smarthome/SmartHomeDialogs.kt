package com.nuvio.tv.ui.screens.smarthome

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import com.nuvio.tv.R
import com.nuvio.tv.cameras.Camera
import com.nuvio.tv.cameras.CameraView
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.smarthome.AlertTopic
import com.nuvio.tv.core.smarthome.HomeAlert
import com.nuvio.tv.core.smarthome.HomeAlerts
import com.nuvio.tv.core.smarthome.Ntfy
import com.nuvio.tv.core.smarthome.newTopic
import com.nuvio.tv.core.smarthome.topicFrom
import com.nuvio.tv.ui.components.NuvioActionButton
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.NuvioMenuDialog
import com.nuvio.tv.ui.components.NuvioMenuRow
import com.nuvio.tv.ui.screens.collection.requestFocusWhenReady
import com.nuvio.tv.ui.screens.settings.SettingsLockGate
import com.nuvio.tv.ui.screens.settings.SettingsPickerOption
import com.nuvio.tv.ui.screens.settings.SettingsSingleChoiceDialog
import com.nuvio.tv.ui.screens.today.AskForm
import com.nuvio.tv.ui.screens.today.Line
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Makes a topic, or takes one that is typed, and then shows its code. On a profile whose settings are locked it asks for the PIN first. */
@Composable
internal fun AddTopicDialog(onAdd: (AlertTopic) -> Unit, onDismiss: () -> Unit) = SettingsLockGate(onDismiss) {
    var typing by remember { mutableStateOf(false) }
    var added by remember { mutableStateOf<AlertTopic?>(null) }
    val add: (AlertTopic) -> Unit = { onAdd(it); added = it }
    added?.let { return@SettingsLockGate CodeDialog(it, onDismiss) }
    if (typing) NuvioDialog(
        { typing = false }, stringResource(R.string.smart_topic_type), stringResource(R.string.smart_topic_type_sub), suppressFirstKeyUp = false, contentSpacing = NuvioTheme.spacing.md
    ) {
        AskForm(R.string.smart_topic_hint, R.string.camera_add, { typing = false }, secret = false) { typed ->
            val topic = topicFrom(typed)
            if (topic == null) R.string.smart_topic_wrong else { add(topic); null }
        }
    } else NuvioMenuDialog(stringResource(R.string.smart_topic_add), onDismiss, suppressFirstKeyUp = false) {
        val first = firstFocus()
        NuvioMenuRow(stringResource(R.string.smart_topic_new), { add(newTopic()) }, Modifier.focusRequester(first), description = stringResource(R.string.smart_topic_new_sub))
        NuvioMenuRow(stringResource(R.string.smart_topic_type), { typing = true }, description = stringResource(R.string.smart_topic_type_sub))
    }
}

/** What there is to do with [topic]. */
@Composable
internal fun TopicDialog(topic: AlertTopic, cameras: List<Camera>, onDismiss: () -> Unit) = SettingsLockGate(onDismiss) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val none = stringResource(R.string.smart_topic_camera_none)
    if (code) return@SettingsLockGate CodeDialog(topic) { code = false }
    if (choosing) return@SettingsLockGate SettingsSingleChoiceDialog(
        title = stringResource(R.string.smart_topic_camera), subtitle = stringResource(R.string.smart_topic_camera_sub),
        options = listOf(SettingsPickerOption<String?>(null, none)) + cameras.map { SettingsPickerOption<String?>(it.link, it.name) },
        selectedValue = topic.camera,
        onOptionSelected = { link -> HomeAlerts.update(context) { it.with(topic.copy(camera = link)) }; choosing = false },
        onDismiss = { choosing = false }
    )
    NuvioMenuDialog(topic.name, onDismiss, subtitle = if (failed) stringResource(R.string.smart_topic_test_failed) else null, suppressFirstKeyUp = false) {
        val first = firstFocus()
        val test = stringResource(R.string.smart_topic_test_text)
        NuvioMenuRow(
            stringResource(R.string.smart_topic_camera), { choosing = true }, Modifier.focusRequester(first),
            value = cameras.firstOrNull { it.link == topic.camera }?.name ?: none, enabled = cameras.isNotEmpty(),
            description = if (cameras.isEmpty()) stringResource(R.string.smart_cameras_none) else null
        )
        NuvioMenuRow(stringResource(R.string.smart_topic_test), { scope.launch { failed = false; if (Ntfy.send(topic, test)) onDismiss() else failed = true } })
        NuvioMenuRow(stringResource(R.string.smart_topic_code), { code = true })
        NuvioMenuRow(stringResource(R.string.smart_topic_remove), { onDismiss(); HomeAlerts.update(context) { it.without(topic) } })
    }
}

@Composable
private fun CodeDialog(topic: AlertTopic, onDismiss: () -> Unit) =
    NuvioDialog(onDismiss, topic.name, stringResource(R.string.smart_topic_code_sub), suppressFirstKeyUp = false, contentSpacing = NuvioTheme.spacing.md) { TopicCode(topic, onDismiss) }

/** What is in [CodeDialog]. */
@Composable
internal fun ColumnScope.TopicCode(topic: AlertTopic, onDismiss: () -> Unit) {
    val first = firstFocus()
    val code by produceState<Bitmap?>(null, topic.link) { value = withContext(Dispatchers.Default) { QrCodeGenerator.generate(topic.link, 512) } }
    code?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.size(200.dp).align(Alignment.CenterHorizontally)) }
    Line(topic.link, lines = 2)
    NuvioMenuRow(stringResource(R.string.cameras_done), onDismiss, Modifier.focusRequester(first))
}

/** All of [alert], and the [camera] it is about. */
@Composable
internal fun AlertDialog(alert: HomeAlert, camera: Camera?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    NuvioDialog(onDismiss, alert.topic.substringAfterLast('/'), whenOf(alert), width = 640.dp, suppressFirstKeyUp = false, contentSpacing = NuvioTheme.spacing.md) {
        val first = firstFocus()
        if (alert.title.isNotBlank()) Line(alert.title, style = MaterialTheme.typography.titleLarge, lines = 3)
        Line(alert.text, lines = 10)
        Row(horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
            if (camera != null) NuvioActionButton(stringResource(R.string.smart_alert_camera), { onDismiss(); CameraView.open(camera) }, Modifier.focusRequester(first), primary = true)
            NuvioActionButton(stringResource(R.string.action_close), onDismiss, if (camera == null) Modifier.focusRequester(first) else Modifier)
            NuvioActionButton(stringResource(R.string.action_delete), { onDismiss(); HomeAlerts.update(context) { book -> book.copy(alerts = book.alerts - alert) } })
        }
    }
}

/** For the row that has the highlight when a pop-up opens. */
@Composable
private fun firstFocus(): FocusRequester {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { requestFocusWhenReady(first) }
    return first
}
