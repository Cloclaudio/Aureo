package com.aureo.player.ui.browser

import android.net.Uri
import com.aureo.player.data.BrowserEntry
import com.aureo.player.data.FolderRepository
import com.aureo.player.data.SortOrder
import com.aureo.player.data.SortPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

@OptIn(ExperimentalCoroutinesApi::class)
class BrowserViewModelTest {

    private val dispatcher: TestDispatcher = StandardTestDispatcher()

    private val rootUri: Uri = Mockito.mock(Uri::class.java)
    private val childUri: Uri = Mockito.mock(Uri::class.java)
    private val otherRootUri: Uri = Mockito.mock(Uri::class.java)

    private lateinit var repo: FakeRepository
    private lateinit var prefs: FakeSortPreferences
    private lateinit var vm: BrowserViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repo = FakeRepository()
        prefs = FakeSortPreferences()
        vm = BrowserViewModel(saf = repo, direct = FakeRepository(), prefs = prefs)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun file(name: String, modified: Long = 0) = BrowserEntry(
        name, Mockito.mock(Uri::class.java), isDirectory = false, extension = "flac", lastModified = modified,
    )

    private fun dir(name: String, uri: Uri) = BrowserEntry(name, uri, isDirectory = true)

    @Test
    fun `setRoot lists the folder sorted by the current order`() = runTest(dispatcher) {
        repo.listings[rootUri] = listOf(file("b.flac"), dir("Album", childUri), file("a.flac"))

        vm.setRoot(rootUri, isDirect = false)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(listOf("Album", "a.flac", "b.flac"), state.entries.map { it.name })
        assertEquals(1, state.stack.size)
        assertFalse(state.loading)
    }

    @Test
    fun `enter pushes the folder and goUp returns to the parent`() = runTest(dispatcher) {
        repo.listings[rootUri] = listOf(dir("Album", childUri))
        repo.listings[childUri] = listOf(file("track.flac"))
        vm.setRoot(rootUri, isDirect = false)
        advanceUntilIdle()

        vm.enter(vm.state.value.entries.single())
        advanceUntilIdle()

        assertEquals(2, vm.state.value.stack.size)
        assertEquals(listOf("track.flac"), vm.state.value.entries.map { it.name })
        assertTrue(vm.state.value.canGoUp)

        assertTrue(vm.goUp())
        advanceUntilIdle()

        assertEquals(1, vm.state.value.stack.size)
        assertEquals(listOf("Album"), vm.state.value.entries.map { it.name })
        assertFalse(vm.goUp())
    }

    @Test
    fun `changing the sort order re-sorts in place without reloading`() = runTest(dispatcher) {
        repo.listings[rootUri] = listOf(file("a.flac", modified = 100), file("b.flac", modified = 200))
        vm.setRoot(rootUri, isDirect = false)
        advanceUntilIdle()
        assertEquals(listOf("a.flac", "b.flac"), vm.state.value.entries.map { it.name })
        assertEquals(1, repo.listCalls)

        vm.setSortOrder(SortOrder.DATE_NEW)
        advanceUntilIdle()

        assertEquals(SortOrder.DATE_NEW, vm.state.value.sortOrder)
        assertEquals(listOf("b.flac", "a.flac"), vm.state.value.entries.map { it.name })
        assertEquals(1, repo.listCalls) // re-sorted from the cached listing, no reload
    }

    @Test
    fun `a stale load that finishes late is discarded (anti-race token)`() = runTest(dispatcher) {
        repo.listings[rootUri] = listOf(file("first.flac"))
        repo.listings[otherRootUri] = listOf(file("second.flac"))
        val gate = CompletableDeferred<Unit>()
        repo.gates[rootUri] = gate

        vm.setRoot(rootUri, isDirect = false) // parks on the gate
        vm.setRoot(otherRootUri, isDirect = false) // completes immediately
        advanceUntilIdle()
        assertEquals(listOf("second.flac"), vm.state.value.entries.map { it.name })

        gate.complete(Unit) // the stale first load now finishes...
        advanceUntilIdle()

        // ...and must not overwrite the newer navigation.
        assertEquals(listOf("second.flac"), vm.state.value.entries.map { it.name })
        assertEquals(otherRootUri, vm.state.value.currentFolder)
    }
}

/** In-memory repository; a gate on a folder suspends its listing until completed. */
private class FakeRepository : FolderRepository {
    val listings = mutableMapOf<Uri, List<BrowserEntry>>()
    val gates = mutableMapOf<Uri, CompletableDeferred<Unit>>()
    var listCalls = 0
        private set

    override suspend fun list(folder: Uri): List<BrowserEntry> {
        listCalls++
        gates[folder]?.await()
        return listings[folder].orEmpty()
    }

    override suspend fun findCover(folder: Uri): Uri? = null

    override fun displayName(folder: Uri): String = "folder"
}

private class FakeSortPreferences : SortPreferences {
    private val flow = MutableStateFlow(SortOrder.NAME_ASC)
    override val sortOrder: Flow<SortOrder> get() = flow
    override suspend fun setSortOrder(order: SortOrder) {
        flow.value = order
    }
}
