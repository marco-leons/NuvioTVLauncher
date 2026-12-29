package com.nuvio.tv.ui.screens.addon

import com.nuvio.tv.core.catalog.BuiltInCatalogs
import com.nuvio.tv.core.sync.homeCatalogKey
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.data.mediaserver.ServerCatalog
import com.nuvio.tv.domain.model.Addon
import com.nuvio.tv.domain.model.CatalogDescriptor
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditHomeViewModelTest {
    @Before fun before() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun after() = Dispatchers.resetMain()

    @Test
    fun `rows ask for their pictures from the top down and none waits for another`() = runTest {
        val names = List(9) { "catalog$it" }
        val addon = Addon(
            id = "addon", name = "Add-on", version = "1", description = null, logo = null, baseUrl = "https://example.org",
            catalogs = names.map { CatalogDescriptor(type = ContentType.MOVIE, id = it, name = it) }, types = listOf(ContentType.MOVIE), resources = emptyList()
        )
        val asked = mutableListOf<String>()
        val slow: Flow<NetworkResult<CatalogRow>> = flow { awaitCancellation() }
        val catalogs = mockk<CatalogRepository> {
            every { getCatalog(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers { asked += arg<String>(3); slow }
        }
        val installed = MutableStateFlow(emptyList<Addon>())
        val viewModel = EditHomeViewModel(
            mockk<AddonRepository> { every { getInstalledAddons() } returns installed }, mockk<ServerCatalog> { every { addons } returns flowOf(emptyList()) },
            BuiltInCatalogs.None, mockk(relaxed = true), catalogs, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)
        )
        names.forEach { name ->
            viewModel.wantPictures(
                CatalogOrderItem(
                    key = homeCatalogKey("addon", "movie", name), disableKey = name, catalogName = name, addonName = "Add-on", addonId = "addon",
                    typeLabel = "Movie", isDisabled = false, canMoveUp = true, canMoveDown = true, canMove = true
                )
            )
        }
        advanceUntilIdle()
        assertEquals(emptyList<String>(), asked)
        installed.value = listOf(addon)
        advanceUntilIdle()
        assertEquals(names, asked)
    }
}
