package io.github.mangi.eta.ui.screens.providers

import android.content.Context
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.model.CustomHeader
import io.github.mangi.eta.data.model.CustomProviderSetting
import io.github.mangi.eta.data.model.Model
import io.github.mangi.eta.data.model.ModelSource
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.repository.ModelRepository
import io.github.mangi.eta.data.repository.ProviderRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LongPressReorderTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        EtaDatabase.closeForTests()
        context.deleteDatabase("eta.db")
        SettingsDataStore.init(context)
        ProviderRepository.init(context)
        runBlocking {
            SettingsDataStore.setSelection(providerId = null, modelId = null)
        }
    }

    @After
    fun tearDown() {
        EtaDatabase.closeForTests()
    }

    @Test
    fun moveListItemMovesForwardWithoutMutatingInput() {
        val items = listOf("a", "b", "c", "d")

        val forwardToMiddle = moveListItem(items, fromIndex = 0, toIndex = 2)
        val forwardToEnd = moveListItem(items, fromIndex = 0, toIndex = 3)
        val forwardAdjacent = moveListItem(items, fromIndex = 1, toIndex = 2)

        assertEquals(listOf("b", "c", "a", "d"), forwardToMiddle)
        assertEquals(listOf("b", "c", "d", "a"), forwardToEnd)
        assertEquals(listOf("a", "c", "b", "d"), forwardAdjacent)
        assertNotSame(items, forwardToMiddle)
        assertEquals(listOf("a", "b", "c", "d"), items)
    }

    @Test
    fun moveListItemMovesBackwardWithoutMutatingInput() {
        val items = listOf("a", "b", "c", "d")

        val backwardToMiddle = moveListItem(items, fromIndex = 3, toIndex = 1)
        val backwardToStart = moveListItem(items, fromIndex = 3, toIndex = 0)
        val backwardAdjacent = moveListItem(items, fromIndex = 2, toIndex = 1)

        assertEquals(listOf("a", "d", "b", "c"), backwardToMiddle)
        assertEquals(listOf("d", "a", "b", "c"), backwardToStart)
        assertEquals(listOf("a", "c", "b", "d"), backwardAdjacent)
        assertNotSame(items, backwardToMiddle)
        assertEquals(listOf("a", "b", "c", "d"), items)
    }

    @Test
    fun moveListItemWithSameIndexIsNoOpReturningOriginalList() {
        val items = listOf("a", "b", "c", "d")

        for (index in items.indices) {
            val result = moveListItem(items, fromIndex = index, toIndex = index)
            assertSame(items, result)
            assertEquals(items, result)
        }
    }

    @Test
    fun moveListItemWithOutOfBoundsOrTrivialListsReturnsOriginalListUnchanged() {
        val items = listOf("a", "b", "c", "d")
        assertSame(items, moveListItem(items, fromIndex = -1, toIndex = 2))
        assertSame(items, moveListItem(items, fromIndex = 1, toIndex = -1))
        assertSame(items, moveListItem(items, fromIndex = 4, toIndex = 1))
        assertSame(items, moveListItem(items, fromIndex = 1, toIndex = 4))
        assertSame(items, moveListItem(items, fromIndex = -2, toIndex = 10))
        assertEquals(listOf("a", "b", "c", "d"), items)

        val empty = emptyList<String>()
        assertSame(empty, moveListItem(empty, fromIndex = 0, toIndex = 0))
        assertSame(empty, moveListItem(empty, fromIndex = 0, toIndex = 1))
        assertSame(empty, moveListItem(empty, fromIndex = -1, toIndex = 0))

        val single = listOf("only")
        assertSame(single, moveListItem(single, fromIndex = 0, toIndex = 0))
        assertSame(single, moveListItem(single, fromIndex = 0, toIndex = 1))
        assertSame(single, moveListItem(single, fromIndex = -1, toIndex = 0))
    }

    @Test
    fun moveListItemPreservesInvertibilityAndMatchesSequentialAdjacentSwaps() {
        val items = listOf("p0", "p1", "p2", "p3", "p4")

        for (from in items.indices) {
            for (to in items.indices) {
                val moved = moveListItem(items, from, to)
                assertEquals(items.size, moved.size)
                assertEquals(items.toSet(), moved.toSet())
                assertEquals(items[from], moved[to])
                assertEquals(items, moveListItem(moved, to, from))

                var stepped = items
                var cursor = from
                val step = if (to >= from) 1 else -1
                while (cursor != to) {
                    val next = cursor + step
                    stepped = moveListItem(stepped, cursor, next)
                    cursor = next
                }
                assertEquals(moved, stepped)
            }
        }
    }

    @Test
    fun tagChipToneCoversAllSemanticTones() {
        assertEquals(
            listOf(
                TagChipTone.Normal,
                TagChipTone.Emphasized,
                TagChipTone.Success,
                TagChipTone.Warning,
                TagChipTone.Info,
            ),
            TagChipTone.entries,
        )
    }

    @Test
    fun reorderModelsPersistsUpdatedSortOrderAcrossRoomReload() = runBlocking {
        val initialModels = listOf(
            testModel(id = "m0", modelId = "model-0", sortOrder = 0, source = ModelSource.REMOTE),
            testModel(id = "m1", modelId = "model-1", sortOrder = 1, contextWindowOverride = 128_000),
            testModel(id = "m2", modelId = "model-2", sortOrder = 2, isEnabled = false),
            testModel(
                id = "m3",
                modelId = "model-3",
                sortOrder = 3,
                customHeaders = listOf(CustomHeader("x-model-tag", "keep")),
            ),
        )
        ProviderRepository.addProvider(testProvider(id = PROVIDER_ID, models = initialModels))

        val dragged = moveListItem(moveListItem(initialModels, 0, 2), 3, 1)
        val expectedIds = listOf("m1", "m3", "m2", "m0")
        assertEquals(expectedIds, dragged.map(Model::id))

        ModelRepository.reorderModels(PROVIDER_ID, dragged.map(Model::id))

        val immediate = ModelRepository.modelsByProvider(PROVIDER_ID)
        assertEquals(expectedIds, immediate.map(Model::id))
        assertEquals(listOf(0, 1, 2, 3), immediate.map(Model::sortOrder))
        assertEquals(expectedIds, ModelRepository.allModelsByProviderFlow(PROVIDER_ID).first().map(Model::id))
        assertEquals(listOf("m1", "m3", "m0"), ModelRepository.modelsByProviderFlow(PROVIDER_ID).first().map(Model::id))

        // Close Room without deleting the database file to verify sort_order persists across reloads.
        EtaDatabase.closeForTests()

        val reloaded = ModelRepository.modelsByProvider(PROVIDER_ID)
        assertEquals(expectedIds, reloaded.map(Model::id))
        assertEquals(listOf(0, 1, 2, 3), reloaded.map(Model::sortOrder))
        assertEquals(expectedIds, ProviderRepository.providerById(PROVIDER_ID)!!.models.map(Model::id))
        assertEquals(
            listOf(0, 1, 2, 3),
            EtaDatabase.get(context).providerDao().models(PROVIDER_ID).map { it.sortOrder },
        )

        assertEquals(128_000, reloaded[0].contextWindowOverride)
        assertEquals(listOf(CustomHeader("x-model-tag", "keep")), reloaded[1].customHeaders)
        assertFalse(reloaded[2].isEnabled)
        assertEquals(ModelSource.REMOTE, reloaded[3].source)
    }

    @Test
    fun reorderModelsAppendsUnspecifiedModelsAndIgnoresUnknownIdsAcrossReload() = runBlocking {
        val initialModels = listOf(
            testModel(id = "m0", modelId = "model-0", sortOrder = 0),
            testModel(id = "m1", modelId = "model-1", sortOrder = 1),
            testModel(id = "m2", modelId = "model-2", sortOrder = 2),
            testModel(id = "m3", modelId = "model-3", sortOrder = 3),
        )
        ProviderRepository.addProvider(testProvider(id = PROVIDER_ID, models = initialModels))

        ModelRepository.reorderModels(PROVIDER_ID, listOf("m3", "missing-id", "m1"))

        EtaDatabase.closeForTests()

        val reloaded = ModelRepository.modelsByProvider(PROVIDER_ID)
        assertEquals(listOf("m3", "m1", "m0", "m2"), reloaded.map(Model::id))
        assertEquals(listOf(0, 1, 2, 3), reloaded.map(Model::sortOrder))
    }

    @Test
    fun reorderProvidersPersistsUpdatedSortOrderAcrossRoomReloadWithoutDeletingModels() = runBlocking {
        val providers = listOf("p0", "p1", "p2", "p3").map { providerId ->
            testProvider(
                id = providerId,
                models = listOf(testModel(id = "$providerId-model", modelId = "$providerId-api", sortOrder = 0)),
            )
        }
        providers.forEach { ProviderRepository.addProvider(it) }

        ProviderRepository.reorderProviders(emptyList())
        assertEquals(listOf("p0", "p1", "p2", "p3"), ProviderRepository.allProviders().map(ProviderSetting::id))

        ProviderRepository.reorderProviders(listOf("p2", "unknown-provider", "p0", "p2"))

        EtaDatabase.closeForTests()

        val reloaded = ProviderRepository.allProviders()
        val expectedIds = listOf("p2", "p0", "p1", "p3")
        assertEquals(expectedIds, reloaded.map(ProviderSetting::id))
        assertEquals(listOf(0, 1, 2, 3), reloaded.map(ProviderSetting::sortOrder))
        assertEquals(expectedIds, ProviderRepository.providersFlow().first().map(ProviderSetting::id))
        assertEquals(
            expectedIds.associateWith { listOf("$it-model") },
            reloaded.associate { provider -> provider.id to provider.models.map(Model::id) },
        )
    }

    private fun testProvider(
        id: String,
        models: List<Model>,
    ): CustomProviderSetting = CustomProviderSetting(
        id = id,
        name = "Provider $id",
        baseUrl = "https://example.invalid/$id/v1",
        models = models,
    )

    private fun testModel(
        id: String,
        modelId: String,
        sortOrder: Int,
        isEnabled: Boolean = true,
        contextWindowOverride: Int? = null,
        customHeaders: List<CustomHeader> = emptyList(),
        source: ModelSource = ModelSource.MANUAL,
    ): Model = Model(
        id = id,
        modelId = modelId,
        displayName = "Model $id",
        isEnabled = isEnabled,
        sortOrder = sortOrder,
        contextWindowOverride = contextWindowOverride,
        customHeaders = customHeaders,
        source = source,
        createdAt = 1_000L + sortOrder,
    )

    private companion object {
        const val PROVIDER_ID = "reorder-provider"
    }
}
