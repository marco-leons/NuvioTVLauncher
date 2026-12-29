@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.core.network.NetworkConnectionKind
import com.nuvio.tv.core.network.NetworkTransport
import com.nuvio.tv.core.network.networkConnectionKind
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.keepLtr

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SignalWifiOff
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.getSystemService
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.player.LastPlaybackDiagnostics
import kotlinx.coroutines.CoroutineScope
import androidx.compose.foundation.lazy.LazyListScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private enum class NetworkTestState { Idle, TestingLatency, TestingDownload, Done, Error }

private fun getConnectionType(context: android.content.Context): NetworkConnectionKind {
    val cm = context.getSystemService<ConnectivityManager>() ?: return NetworkConnectionKind.Offline
    return runCatching {
        val active = cm.activeNetwork
        val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
        if (active == null || activeCaps == null) {
            NetworkConnectionKind.Offline
        } else {
            networkConnectionKind(activeCaps.toTransportSet()) {
                @Suppress("DEPRECATION")
                cm.allNetworks
                    .filter { it != active }
                    .mapNotNull { cm.getNetworkCapabilities(it) }
                    .filter { it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) }
                    .map { it.toTransportSet() }
            }
        }
    }.getOrDefault(NetworkConnectionKind.Offline)
}

private fun NetworkCapabilities.toTransportSet(): Set<NetworkTransport> {
    return buildSet {
        if (hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add(NetworkTransport.Wifi)
        if (hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add(NetworkTransport.Ethernet)
        if (hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add(NetworkTransport.Cellular)
        if (hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add(NetworkTransport.Vpn)
    }
}

@Composable
private fun ConnectionStatusBadge(type: NetworkConnectionKind) {
    val (icon, label, color) = when (type) {
        NetworkConnectionKind.Wifi -> Triple(Icons.Default.Wifi, stringResource(R.string.network_connection_wifi), NuvioTheme.colors.Success)
        NetworkConnectionKind.Ethernet -> Triple(Icons.Default.Wifi, stringResource(R.string.network_connection_ethernet), NuvioTheme.colors.Success)
        NetworkConnectionKind.Offline -> Triple(Icons.Default.SignalWifiOff, stringResource(R.string.network_connection_offline), NuvioTheme.colors.Error)
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = NuvioTheme.spacing.md, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(NuvioTheme.spacing.lg),
            tint = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = color
        )
    }
}

private suspend fun fetchFastComUrls(context: android.content.Context): List<String> = withContext(Dispatchers.IO) {
    // 1. Load fast.com page to find the app JS bundle URL
    val html = (URL("https://fast.com").openConnection() as HttpURLConnection).run {
        connectTimeout = 10_000
        readTimeout = 15_000
        setRequestProperty("User-Agent", "Mozilla/5.0")
        inputStream.bufferedReader().use { it.readText() }.also { disconnect() }
    }
    val scriptPath = Regex("""<script src="(/app[^"]+\.js)"""").find(html)?.groupValues?.get(1)
        ?: throw Exception(context.getString(com.nuvio.tv.R.string.network_fast_error_script_path_missing))

    // 2. Extract the API token from the JS bundle
    val js = (URL("https://fast.com$scriptPath").openConnection() as HttpURLConnection).run {
        connectTimeout = 10_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "Mozilla/5.0")
        inputStream.bufferedReader().use { it.readText() }.also { disconnect() }
    }
    val token = Regex("""token:"([^"]+)"""").find(js)?.groupValues?.get(1)
        ?: throw Exception(context.getString(com.nuvio.tv.R.string.network_fast_error_token_missing))

    // 3. Fetch CDN URLs from the speed-test API
    val apiJson = (URL("https://api.fast.com/netflix/speedtest/v2?https=true&token=$token&urlCount=15")
        .openConnection() as HttpURLConnection).run {
        connectTimeout = 5_000
        readTimeout = 10_000
        setRequestProperty("User-Agent", "Mozilla/5.0")
        inputStream.bufferedReader().use { it.readText() }.also { disconnect() }
    }
    val targets = JSONObject(apiJson).getJSONArray("targets")
    (0 until targets.length()).map { targets.getJSONObject(it).getString("url") }
}

/** The speed test and the stream test, kept for as long as the page is open so scrolling doesn't stop them. */
internal class NetworkTests(private val context: android.content.Context, private val scope: CoroutineScope) {
    private var connectionType by mutableStateOf(getConnectionType(context))
    private var testState by mutableStateOf(NetworkTestState.Idle)
    private var latencyMs by mutableStateOf<Long?>(null)
    private var downloadMbps by mutableStateOf<Double?>(null)
    private var errorMessage by mutableStateOf<String?>(null)

    // The stream test uses the last stream played.
    private var lastStreamUrl by mutableStateOf<String?>(null)
    private var lastHeadersMap = emptyMap<String, String>()
    private var estimatedBitrate by mutableStateOf<Long?>(null)
    private var streamTestState by mutableStateOf("Idle")
    private var streamBaselineSpeed by mutableStateOf<Double?>(null)
    private var streamParallel1Speed by mutableStateOf<Double?>(null)
    private var streamParallel4Speed by mutableStateOf<Double?>(null)
    private var streamParallel8Speed by mutableStateOf<Double?>(null)
    private var streamParallel16Speed by mutableStateOf<Double?>(null)
    private var streamErrorMessage by mutableStateOf<String?>(null)

    suspend fun useLastPlayback(playback: LastPlaybackDiagnostics) {
        val url = playback.streamUrl
        lastStreamUrl = url
        lastHeadersMap = playback.headersJson?.takeIf { it.isNotBlank() }?.let { headers ->
            runCatching {
                val json = JSONObject(headers)
                json.keys().asSequence().associateWith { json.getString(it) }
            }.getOrNull()
        }.orEmpty()
        val formatBitrate = playback.videoBitrate.takeIf { it > 0 }?.toLong()
        estimatedBitrate = when {
            formatBitrate != null -> formatBitrate
            url.isNullOrBlank() || playback.durationMs <= 0 -> null
            else -> withContext(Dispatchers.IO) {
                val size = com.nuvio.tv.core.network.StreamSpeedTester.getStreamContentLength(url, lastHeadersMap)
                if (size > 0) ((size * 8.0) / (playback.durationMs / 1000.0)).toLong() else null
            }
        }
    }

    private fun runStreamDiagnostics() {
        val url = lastStreamUrl?.takeIf { it.isNotBlank() } ?: return
        scope.launch {
            streamBaselineSpeed = null
            streamParallel1Speed = null
            streamParallel4Speed = null
            streamParallel8Speed = null
            streamParallel16Speed = null
            streamErrorMessage = null

            try {
                streamTestState = "Baseline"
                val baseline = com.nuvio.tv.core.network.StreamSpeedTester.runBaselineTest(
                    url,
                    lastHeadersMap
                )
                streamBaselineSpeed = baseline

                if (baseline <= 0.0) {
                    streamErrorMessage = context.getString(R.string.stream_test_error_connection)
                    streamTestState = "Error"
                    return@launch
                }

                val measureChunkBytes =
                    com.nuvio.tv.data.local.PlayerSettings.DEFAULT_PARALLEL_CHUNK_SIZE_KB.toLong() * 1024L

                streamTestState = "Parallel1"
                streamParallel1Speed = com.nuvio.tv.core.network.StreamSpeedTester.runParallelChunkTest(
                    url,
                    lastHeadersMap,
                    chunkSizeBytes = measureChunkBytes,
                    parallelConnections = 1
                ).mbps

                streamTestState = "Parallel4"
                streamParallel4Speed = com.nuvio.tv.core.network.StreamSpeedTester.runParallelChunkTest(
                    url,
                    lastHeadersMap,
                    chunkSizeBytes = measureChunkBytes,
                    parallelConnections = 4
                ).mbps

                streamTestState = "Parallel8"
                streamParallel8Speed = com.nuvio.tv.core.network.StreamSpeedTester.runParallelChunkTest(
                    url,
                    lastHeadersMap,
                    chunkSizeBytes = measureChunkBytes,
                    parallelConnections = 8
                ).mbps

                streamTestState = "Parallel16"
                streamParallel16Speed = com.nuvio.tv.core.network.StreamSpeedTester.runParallelChunkTest(
                    url,
                    lastHeadersMap,
                    chunkSizeBytes = measureChunkBytes,
                    parallelConnections = 16
                ).mbps

                streamTestState = "Done"
            } catch (e: java.lang.Exception) {
                streamErrorMessage = e.localizedMessage ?: context.getString(R.string.error_unknown)
                streamTestState = "Error"
            }
        }
    }

    private fun runSpeedTest() {
        scope.launch {
            connectionType = getConnectionType(context)
            testState = NetworkTestState.TestingLatency
            latencyMs = null
            downloadMbps = null
            errorMessage = null

            try {
                // ── Latency: average 3 round-trips to Cloudflare ─────────────
                var totalMs = 0L
                withContext(Dispatchers.IO) {
                    repeat(3) {
                        val conn = URL("https://cloudflare.com/cdn-cgi/trace")
                            .openConnection() as HttpURLConnection
                        conn.requestMethod = "GET"
                        conn.connectTimeout = 5_000
                        conn.readTimeout = 5_000
                        val t0 = System.currentTimeMillis()
                        conn.connect()
                        conn.inputStream.use { it.read() }
                        totalMs += System.currentTimeMillis() - t0
                        conn.disconnect()
                    }
                }
                latencyMs = totalMs / 3

                // ── Download: parallel streams from fast.com for 10 s ────────
                testState = NetworkTestState.TestingDownload
                val (totalBytes, elapsed) = withContext(Dispatchers.IO) {
                    val urls = fetchFastComUrls(context)
                    val deadline = System.currentTimeMillis() + 10_000L
                    val startTime = System.currentTimeMillis()

                    // Open 4 connections per URL → 60 parallel streams total
                    val streams = urls.flatMap { url -> List(4) { url } }
                    coroutineScope {
                        val jobs = streams.map { url ->
                            async {
                                var bytes = 0L
                                val buf = ByteArray(65536)
                                try {
                                    val conn = URL(url).openConnection() as HttpURLConnection
                                    conn.connectTimeout = 5_000
                                    conn.readTimeout = 15_000
                                    conn.connect()
                                    conn.inputStream.use { stream ->
                                        var read: Int = 0
                                        while (System.currentTimeMillis() < deadline &&
                                            stream.read(buf).also { read = it } != -1
                                        ) {
                                            bytes += read
                                        }
                                    }
                                    conn.disconnect()
                                } catch (_: Exception) {}
                                bytes
                            }
                        }
                        val total = jobs.awaitAll().sum()
                        Pair(total, System.currentTimeMillis() - startTime)
                    }
                }
                downloadMbps = if (elapsed > 0) (totalBytes * 8.0) / (elapsed * 1000.0) else 0.0
                // Best quality's line speed for sources not played yet (StreamThroughputStore, DeviceMatchScore).
                downloadMbps?.takeIf { it > 0.0 }?.let { com.nuvio.tv.core.player.StreamThroughputStore.saveBaseline(it) }
                testState = NetworkTestState.Done

            } catch (e: Exception) {
                errorMessage = e.localizedMessage ?: context.getString(R.string.error_unknown)
                testState = NetworkTestState.Error
            }
        }
    }

    /** The tests and their results, as cards for a settings page's list. */
    fun items(list: LazyListScope) = with(list) {
        item(key = "network_tests") {
            SettingsGroupCard(
                modifier = Modifier.fillMaxWidth(),
                title = stringResource(R.string.advanced_section_network_tests)
            ) {
                val streamUrl = lastStreamUrl
                val isRunning = testState == NetworkTestState.TestingLatency ||
                        testState == NetworkTestState.TestingDownload
                SettingsActionRow(
                    title = stringResource(
                        if (isRunning) R.string.network_speed_test_running
                        else R.string.network_speed_test_run
                    ),
                    subtitle = stringResource(R.string.network_speed_test_subtitle),
                    value = if (isRunning) stringResource(
                        when (testState) {
                            NetworkTestState.TestingLatency -> R.string.network_testing_latency
                            else -> R.string.network_testing_download
                        }
                    ) else null,
                    onClick = { if (!isRunning) runSpeedTest() }
                )
                val isStreamRunning = streamTestState != "Idle" && streamTestState != "Done" && streamTestState != "Error"
                val hasStream = !streamUrl.isNullOrBlank()
                // A link served from this device, such as a built-in Usenet
                // session, closes with its playback: there is no server to test.
                val localStream = hasStream && android.net.Uri.parse(streamUrl).host in
                    setOf("127.0.0.1", "localhost", "::1", "[::1]")
                SettingsActionRow(
                    title = stringResource(
                        if (isStreamRunning) R.string.stream_test_btn_running
                        else R.string.stream_test_card_title
                    ),
                    subtitle = if (localStream) {
                        stringResource(R.string.stream_test_local_stream)
                    } else if (hasStream) {
                        stringResource(R.string.stream_test_server_label, streamUrl.let { android.net.Uri.parse(it).host } ?: stringResource(R.string.stream_quality_unknown))
                    } else {
                        stringResource(R.string.stream_test_no_stream)
                    },
                    value = if (isStreamRunning) {
                        when (streamTestState) {
                            "Baseline" -> stringResource(R.string.stream_test_btn_measuring_baseline)
                            "Parallel1" -> stringResource(R.string.stream_test_btn_measuring_parallel1)
                            "Parallel4" -> stringResource(R.string.stream_test_btn_measuring_parallel4)
                            "Parallel8" -> stringResource(R.string.stream_test_btn_measuring_parallel8)
                            "Parallel16" -> stringResource(R.string.stream_test_btn_measuring_parallel16)
                            else -> stringResource(R.string.stream_test_btn_running)
                        }
                    } else null,
                    enabled = hasStream && !localStream && !isStreamRunning,
                    onClick = { if (hasStream && !localStream && !isStreamRunning) runStreamDiagnostics() }
                )
            }
        }

        if (testState != NetworkTestState.Idle) {
            item(key = "speed_results") {
                SettingsGroupCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(NuvioTheme.spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.network_results_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = NuvioTheme.colors.TextSecondary
                            )
                            ConnectionStatusBadge(type = connectionType)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl)
                        ) {
                            NetworkMetricCard(
                                modifier = Modifier.weight(1f),
                                icon = Icons.Default.Timer,
                                label = stringResource(R.string.network_latency_label),
                                value = latencyMs?.let { "$it ms" },
                                loading = testState == NetworkTestState.TestingLatency
                            )
                            NetworkMetricCard(
                                modifier = Modifier.weight(1f),
                                icon = Icons.Default.Speed,
                                label = stringResource(R.string.network_download_label),
                                value = downloadMbps?.let { "%.1f Mbps".format(it) },
                                loading = testState == NetworkTestState.TestingDownload
                            )
                        }

                        if (testState == NetworkTestState.Error && errorMessage != null) {
                            Text(
                                text = stringResource(R.string.network_error_prefix, errorMessage!!),
                                style = MaterialTheme.typography.bodySmall,
                                color = NuvioTheme.colors.Error
                            )
                        }

                        Text(
                            text = stringResource(R.string.network_powered_by_fast),
                            style = MaterialTheme.typography.labelSmall,
                            color = NuvioTheme.colors.TextSecondary.copy(alpha = 0.45f)
                        )
                    }
                }
            }
        }

        if (streamTestState != "Idle") {
            item(key = "stream_speed_results") {
                SettingsGroupCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(NuvioTheme.spacing.xs),
                        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.stream_test_section_header),
                                style = MaterialTheme.typography.titleSmall,
                                color = NuvioTheme.colors.TextSecondary
                            )

                            val bitrateMbps = estimatedBitrate?.takeIf { it > 0 }?.let { it.toDouble() / 1_000_000.0 }
                            if (bitrateMbps != null) {
                                Text(
                                    text = stringResource(R.string.stream_test_video_bitrate, "%.1f Mbps".format(bitrateMbps)),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = NuvioTheme.colors.TextPrimary
                                )
                            }
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
                        ) {
                            StreamTestResultRow(
                                label = stringResource(R.string.stream_test_label_baseline),
                                speed = streamBaselineSpeed,
                                isRunning = streamTestState == "Baseline"
                            )
                            StreamTestResultRow(
                                label = stringResource(R.string.stream_test_label_parallel1),
                                speed = streamParallel1Speed,
                                isRunning = streamTestState == "Parallel1"
                            )
                            StreamTestResultRow(
                                label = stringResource(R.string.stream_test_label_parallel4),
                                speed = streamParallel4Speed,
                                isRunning = streamTestState == "Parallel4"
                            )
                            StreamTestResultRow(
                                label = stringResource(R.string.stream_test_label_parallel8),
                                speed = streamParallel8Speed,
                                isRunning = streamTestState == "Parallel8"
                            )
                            StreamTestResultRow(
                                label = stringResource(R.string.stream_test_label_parallel16),
                                speed = streamParallel16Speed,
                                isRunning = streamTestState == "Parallel16"
                            )

                            if (streamTestState == "Error" && streamErrorMessage != null) {
                                Text(
                                    text = stringResource(R.string.stream_test_error_prefix, streamErrorMessage!!),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NuvioTheme.colors.Error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Remembers a page's [NetworkTests], set to the last stream played. */
@Composable
internal fun rememberNetworkTests(playbackViewModel: PlaybackSettingsViewModel = hiltViewModel()): NetworkTests {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tests = remember { NetworkTests(context, scope) }
    val lastPlayback by playbackViewModel.lastPlaybackDiagnostics.collectAsStateWithLifecycle(initialValue = LastPlaybackDiagnostics.EMPTY)
    LaunchedEffect(lastPlayback) { tests.useLastPlayback(lastPlayback) }
    return tests
}

@Composable
private fun NetworkMetricCard(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String?,
    loading: Boolean
) {
    val infiniteTransition = rememberInfiniteTransition(label = "spin")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    Column(
        modifier = modifier.padding(NuvioTheme.spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        Icon(
            imageVector = if (loading) Icons.Default.Refresh else icon,
            contentDescription = null,
            modifier = Modifier
                .size(28.dp)
                .then(if (loading) Modifier.rotate(rotation) else Modifier),
            tint = if (loading) NuvioTheme.colors.Secondary else NuvioTheme.colors.Primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = NuvioTheme.colors.TextSecondary
        )
        Text(
            text = when {
                loading -> "..."
                value != null -> value.keepLtr()
                else -> "–"
            },
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            color = if (value != null && !loading) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextTertiary
        )
    }
}

@Composable
private fun StreamTestResultRow(
    label: String,
    speed: Double?,
    isRunning: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = NuvioTheme.colors.TextSecondary
        )
        Text(
            text = when {
                isRunning -> stringResource(R.string.stream_test_btn_running)
                speed != null -> "%.1f Mbps".format(speed).keepLtr()
                else -> "---"
            },
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
            color = if (speed != null && !isRunning) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextTertiary
        )
    }
}
