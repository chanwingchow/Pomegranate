package com.chow.pomegranate.ui.screen.feature

import com.chow.pomegranate.repository.TimetableTestSession
import com.chow.pomegranate.repository.memoryAcademicSnapshots
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.AcademicAlert
import com.chow.pomegranate.service.academic.affairs.model.AcademicAlertItem
import com.chow.pomegranate.service.academic.affairs.model.AcademicAlertLevel
import com.chow.pomegranate.service.foundation.Semester
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AcademicAlertViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun teardown() {
        Dispatchers.resetMain()
    }

    @Test
    fun failedAutomaticSyncKeepsTheSavedAlertsAndTimestamp() = runTest {
        val snapshots = memoryAcademicSnapshots()
        snapshots.save(LocalAccount("demo"), "academic_alert", AcademicAlert.serializer(), alertPage(1))
        val mock = MockAcademicAffairs(0, 0)
        val service = object : AcademicAffairs by mock {
            override val academic = object : AcademicAffairs.Academic by mock.academic {
                override suspend fun getAcademicAlert(pageIndex: Int): AcademicAlert = error("offline")
            }
        }
        val model = AcademicAlertViewModel(service, TimetableTestSession(), snapshots)
        dispatcher.scheduler.runCurrent()
        assertEquals(alertPage(1), model.uiState.value.page)
        assertTrue(model.uiState.value.cachedAtMillis != null)
        assertFalse(model.uiState.value.canLoadMore)
        assertEquals(AcademicAlertLoad.Refresh, model.uiState.value.error?.load)
    }

    @Test
    fun appendsEachPageOnceAndStopsAtTheServerLastPage() = runTest {
        val requests = mutableListOf<Int>()
        val model = model { page -> requests += page; alertPage(page) }
        dispatcher.scheduler.runCurrent()
        model.loadMore()
        model.loadMore()
        dispatcher.scheduler.runCurrent()
        model.loadMore()
        assertEquals(listOf(1, 2), requests)
        assertEquals(listOf("第 1 页", "第 2 页"), model.descriptions())
        assertFalse(model.uiState.value.hasMorePages)
    }

    @Test
    fun failedAppendPreservesRowsAndRetriesTheSamePage() = runTest {
        val requests = mutableListOf<Int>()
        val model = model { page ->
            requests += page
            if (page == 2 && requests.size == 2) error("网络失败")
            alertPage(page)
        }
        dispatcher.scheduler.runCurrent()
        model.loadMore()
        dispatcher.scheduler.runCurrent()
        assertEquals(listOf("第 1 页"), model.descriptions())
        assertEquals(AcademicAlertLoad.NextPage, model.uiState.value.error?.load)
        model.loadMore()
        model.retryLoadMore()
        dispatcher.scheduler.runCurrent()
        assertEquals(listOf(1, 2, 2), requests)
        assertEquals(listOf("第 1 页", "第 2 页"), model.descriptions())
    }

    @Test
    fun refreshCancelsTheAppendAndReplacesRowsOnlyOnSuccess() = runTest {
        val append = CompletableDeferred<AcademicAlert>()
        val refresh = CompletableDeferred<AcademicAlert>()
        var initialLoaded = false
        val model = model { page ->
            when {
                page == 2 -> append.await()
                initialLoaded -> refresh.await()
                else -> alertPage(1).also { initialLoaded = true }
            }
        }
        dispatcher.scheduler.runCurrent()
        model.loadMore()
        dispatcher.scheduler.runCurrent()
        model.refresh()
        dispatcher.scheduler.runCurrent()
        assertEquals(AcademicAlertLoad.Refresh, model.uiState.value.loading)
        assertEquals(listOf("第 1 页"), model.descriptions())
        refresh.complete(alertPage(1, "刷新后"))
        append.complete(alertPage(2))
        dispatcher.scheduler.runCurrent()
        assertEquals(listOf("刷新后"), model.descriptions())
        assertEquals(1, model.uiState.value.successfulRefreshes)
        assertNull(model.uiState.value.loading)
    }

    @Test
    fun filteringFindsAResultAfterMultipleUnmatchedPagesAndKeepsTheUnfilteredRows() = runTest {
        val requests = mutableListOf<Int>()
        val semester = Semester(2026, Semester.Term.Second)
        val model = model { page ->
            requests += page
            val item = alertPage(page).items.single()
            alertPage(page).copy(
                pageCount = 4, items = listOf(
                    when (page) {
                        1 -> item.copy(level = AcademicAlertLevel.High)
                        2 -> item.copy(semester = semester)
                        else -> item.copy(level = AcademicAlertLevel.High, semester = semester)
                    }
                )
            )
        }
        dispatcher.scheduler.runCurrent()
        model.setFilter(AcademicAlertFilter(AcademicAlertLevel.High, semester))
        dispatcher.scheduler.runCurrent()

        assertEquals(listOf(1, 2, 3), requests)
        assertEquals(
            listOf("第 3 页"),
            model.uiState.value.filteredItems.map(AcademicAlertItem::description)
        )
        assertTrue(model.uiState.value.hasMorePages)
        model.setFilter(AcademicAlertFilter())
        assertEquals(listOf("第 1 页", "第 2 页", "第 3 页"), model.descriptions())
    }

    @Test
    fun aPageThatIsAlreadyLoadingUsesTheMostRecentFilterWhenItArrives() = runTest {
        val secondPage = CompletableDeferred<AcademicAlert>()
        val model = model { page -> if (page == 1) alertPage(1) else secondPage.await() }
        dispatcher.scheduler.runCurrent()
        model.setFilter(AcademicAlertFilter(AcademicAlertLevel.High))
        dispatcher.scheduler.runCurrent()
        assertEquals(AcademicAlertLoad.NextPage, model.uiState.value.loading)
        val latestFilter = AcademicAlertFilter(AcademicAlertLevel.Medium)
        model.setFilter(latestFilter)
        val page = alertPage(2)
        secondPage.complete(
            page.copy(
                items = listOf(
                    page.items.single().copy(level = AcademicAlertLevel.Medium)
                )
            )
        )
        dispatcher.scheduler.runCurrent()

        assertEquals(latestFilter, model.uiState.value.filter)
        assertEquals(
            listOf("第 2 页"),
            model.uiState.value.filteredItems.map(AcademicAlertItem::description)
        )
        assertNull(model.uiState.value.loading)
    }

    private fun model(load: suspend (Int) -> AcademicAlert): AcademicAlertViewModel {
        val mock = MockAcademicAffairs(0, 0)
        val service = object : AcademicAffairs by mock {
            override val academic = object : AcademicAffairs.Academic by mock.academic {
                override suspend fun getAcademicAlert(pageIndex: Int) = load(pageIndex)
            }
        }
        return AcademicAlertViewModel(service, TimetableTestSession(), memoryAcademicSnapshots())
    }

    private fun alertPage(page: Int, description: String = "第 $page 页") = AcademicAlert(
        "demo", page, 2,
        listOf(
            AcademicAlertItem(
                Semester(2026, Semester.Term.First),
                AcademicAlertLevel.Low,
                description,
                ""
            )
        ),
    )

    private fun AcademicAlertViewModel.descriptions() =
        uiState.value.page?.items?.map(AcademicAlertItem::description)
}
