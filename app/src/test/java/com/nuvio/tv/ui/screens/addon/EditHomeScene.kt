package com.nuvio.tv.ui.screens.addon

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.request.allowHardware
import com.nuvio.tv.core.homerows.CollectionPack
import com.nuvio.tv.core.homerows.HomeListKind
import com.nuvio.tv.core.homerows.HomeListRow
import com.nuvio.tv.core.homerows.HomeRowFilter
import com.nuvio.tv.domain.model.Collection
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.livetv.home.HomeLiveRow
import com.nuvio.tv.livetv.home.HomeRowsSetupViewModel
import com.nuvio.tv.livetv.model.LiveTvSettings
import com.nuvio.tv.ui.screens.addrow.AddRowCards
import com.nuvio.tv.ui.screens.addrow.AddRowModels
import com.nuvio.tv.ui.screens.addrow.AddRowPage
import com.nuvio.tv.ui.screens.addrow.AddRowPanel
import com.nuvio.tv.ui.screens.addrow.AddRowPreview
import com.nuvio.tv.ui.screens.addrow.AddRowViewModel
import com.nuvio.tv.ui.screens.addrow.CollectionPacksViewModel
import com.nuvio.tv.ui.screens.addrow.PackState
import com.nuvio.tv.core.homerows.PublicListCard
import com.nuvio.tv.ui.screens.discover.DiscoverPickerState
import com.nuvio.tv.ui.screens.discover.DiscoverPickerTile
import com.nuvio.tv.ui.screens.discover.DiscoverPickerViewModel
import com.nuvio.tv.core.discover.DiscoverSliceGroup
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Edit Home with rows and pictures of its own, for the tests of the page and of its Add a Row. */
internal class EditHomeScene(rowNames: List<String> = List(9) { "A Catalog With Quite A Long Name $it" }) {
    private val folder = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "pictures").apply { mkdirs() }

    init {
        SingletonImageLoader.setUnsafe(
            ImageLoader.Builder(ApplicationProvider.getApplicationContext<android.content.Context>()).allowHardware(false).coroutineContext(Dispatchers.Main.immediate).build()
        )
    }

    private fun picture(n: Int): String {
        val file = File(folder, "$n.png")
        if (!file.exists()) {
            val bitmap = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.HSVToColor(floatArrayOf(n * 37f % 360, 0.55f, 0.65f)))
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
        return file.toURI().toString()
    }

    fun pictures(from: Int) = List(14) { picture((from * 5 + it) % 40) }

    private val sports = HomeLiveRow.sports("")
    val state = MutableStateFlow(CatalogOrderUiState(isLoading = false, items = rowNames.mapIndexed { i, name ->
        CatalogOrderItem(
            key = if (i == 2) "collection_2" else "addon_movie_$i", disableKey = "$i", catalogName = name, addonName = if (i == 2) "3 folders" else "Some Add-on",
            addonId = if (i == 2) "" else "addon", typeLabel = "movie", isDisabled = i >= 7, canMoveUp = i > 0, canMoveDown = true, canMove = true,
            liveRow = sports.takeIf { i == 1 }
        )
    }))
    val order = mockk<CatalogOrderViewModel>(relaxed = true) {
        every { uiState } returns state
        every { enterMoveMode(any()) } answers { state.update { it.copy(movingKey = firstArg()) } }
        every { confirmMove() } answers { state.update { it.copy(movingKey = null) } }
        every { moveDuringDrag(any(), any()) } answers {
            val items = state.value.items.toMutableList()
            val from = items.indexOfFirst { it.key == firstArg<String>() }
            val to = from + secondArg<Int>()
            if (to !in items.indices) null else {
                items.add(to, items.removeAt(from))
                state.update { it.copy(items = items) }
                to
            }
        }
    }
    val offered = MutableStateFlow<RowOffer?>(null)
    val undo = MutableStateFlow<EditHomeViewModel.Removed?>(null)
    val landed = MutableStateFlow<String?>(null)
    val edit = mockk<EditHomeViewModel>(relaxed = true) {
        every { pictures } returns MutableStateFlow(state.value.items.filter { it.liveRow == null }.mapIndexed { i, item -> item.key to this@EditHomeScene.pictures(i) }.toMap())
        every { lists } returns MutableStateFlow(emptyMap())
        every { apps } returns MutableStateFlow(emptyList())
        every { ownCollections } returns MutableStateFlow(setOf("2"))
        every { this@mockk.undo } returns this@EditHomeScene.undo
        every { this@mockk.offered } returns this@EditHomeScene.offered
        every { offeredPictures } returns MutableStateFlow(emptyMap())
        every { this@mockk.landed } returns this@EditHomeScene.landed
        every { landedSeen() } answers { this@EditHomeScene.landed.value = null }
        every { offer(any()) } answers { this@EditHomeScene.offered.value = firstArg() }
        every { aimNowhere() } answers { this@EditHomeScene.offered.value = null }
        every { remove(any(), any(), any()) } answers {
            val item = firstArg<CatalogOrderItem>()
            state.update { now -> now.copy(items = now.items - item) }
            this@EditHomeScene.undo.value = EditHomeViewModel.Removed(item.catalogName) {}
        }
    }
    val setup = mockk<HomeRowsSetupViewModel>(relaxed = true) {
        every { rows } returns MutableStateFlow(listOf(sports))
        every { emptyRowIds } returns MutableStateFlow(setOf(sports.id))
        every { liveRowShown } returns MutableStateFlow(true)
        every { liveSettings } returns MutableStateFlow(LiveTvSettings())
        every { favoritesCount } returns MutableStateFlow(1234)
    }

    private val cards = List(14) {
        val row = HomeListRow(name = "A Public List With Quite A Long Name $it", kind = HomeListKind.TRAKT, listId = it + 1L)
        PublicListCard(row, "MDBList · somebody with a long name · 1400 items", pictures(it + 3))
    }
    val adding = mockk<AddRowViewModel>(relaxed = true) {
        every { full } returns MutableStateFlow(false)
        every { savedSlices } returns MutableStateFlow(setOf("tile1"))
        every { added } returns MutableStateFlow(setOf(cards[1].row.sourceKey))
        every { site } returns MutableStateFlow(null)
        every { publicLists } returns MutableStateFlow(AddRowCards(cards = cards, loading = false))
        every { series } returns MutableStateFlow(AddRowCards(cards = cards, loading = false))
        every { preview } returns MutableStateFlow(AddRowPreview(HomeRowFilter(genre = "genre_878", service = 8, yearFrom = 2020, yearTo = 2029), loading = false))
    }
    private val slices = mockk<DiscoverPickerViewModel>(relaxed = true) {
        every { state } returns MutableStateFlow(
            DiscoverPickerState(DiscoverSliceGroup.MOOD, List(14) { DiscoverPickerTile("tile$it", "A Mood With A Long Name $it", picture(it)) })
        )
    }
    val packs = mockk<CollectionPacksViewModel>(relaxed = true) {
        every { states } returns MutableStateFlow(mapOf(CollectionPack.KAPTAIN to PackState(List(14) {
            Collection("$it", "A Collection With Quite A Long Name $it", folders = listOf(CollectionFolder("$it", "Folder", coverImageUrl = picture(it))))
        }), CollectionPack.PERFECT to PackState(failed = true)))
        every { added } returns MutableStateFlow(setOf("1"))
    }
    /** The collection whose editor was asked for. */
    var edited: String? = null
    val models = AddRowModels(adding, slices, setup, packs)

    @Composable
    fun Page(startAt: String? = null) = NuvioTheme {
        EditHomeScreen({}, {}, { edited = it }, startAt, order, edit, setup) { page, onClose ->
            if (page) AddRowPage(order, edit, onClose, models) else AddRowPanel(order, edit, onClose, models)
        }
    }

    /** The same with a remote in hand. */
    @Composable
    fun TvPage(startAt: String? = null) = CompositionLocalProvider(LocalInputModeManager provides REMOTE) { Page(startAt) }
}

internal val REMOTE = object : InputModeManager {
    override val inputMode = InputMode.Keyboard
    override fun requestInputMode(inputMode: InputMode) = true
}

/** Saves what the screen shows now, when EDIT_HOME_SHOTS names a folder for it. */
internal fun ComposeContentTestRule.shot(name: String) {
    val folder = System.getenv("EDIT_HOME_SHOTS") ?: return
    val view = (onAllNodes(isRoot()).fetchSemanticsNodes().last().root as ViewRootForTest).view
    runOnUiThread {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}
