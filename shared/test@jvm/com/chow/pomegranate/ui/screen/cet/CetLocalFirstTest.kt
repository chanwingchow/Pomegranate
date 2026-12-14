package com.chow.pomegranate.ui.screen.cet

import androidx.lifecycle.viewModelScope
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.chow.pomegranate.data.local.AppDatabase
import com.chow.pomegranate.repository.AppPreferenceRepository
import com.chow.pomegranate.repository.CetExamRepository
import com.chow.pomegranate.service.cet.api.CET
import com.chow.pomegranate.service.cet.model.CetExam
import com.chow.pomegranate.service.cet.model.CetExamItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.format.AmPmMarker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CetLocalFirstTest {
    @Test
    fun reopensTheSharedScheduleAndKeepsItIfBackgroundRefreshFails() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val database = Room.inMemoryDatabaseBuilder<AppDatabase>()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(dispatcher)
            .build()
        val firstExam = exam("First session", 2026)
        val updatedExam = exam("Updated session", 2027)
        var response = CompletableDeferred(firstExam)
        var pdfRequests = 0
        val service = object : CET {
            override suspend fun getExamSchedule() = response.await()

            override suspend fun getExamSchedulePdf(urlString: String): ByteArray {
                pdfRequests++
                return byteArrayOf(1)
            }
        }
        Dispatchers.setMain(dispatcher)
        var model: CetViewModel? = null
        try {
            CetExamRepository(service, AppPreferenceRepository(database)).getCetExam()
            val reopened = CetExamRepository(service, AppPreferenceRepository(database))
            response = CompletableDeferred()
            val viewModel = CetViewModel(reopened).also { model = it }
            val cached = viewModel.uiState.filterIsInstance<CetUiState.Success>().first()
            assertEquals(firstExam, cached.exam)
            assertNotNull(cached.cachedAtMillis)
            assertTrue(cached.updating)
            assertFalse(viewModel.isRefreshing.value)
            assertEquals(0, pdfRequests)

            response.completeExceptionally(IllegalStateException("offline"))
            runCurrent()
            assertEquals(cached.copy(updating = false), assertIs<CetUiState.Success>(viewModel.uiState.value))
            assertEquals(firstExam, reopened.readSavedExam()?.exam)

            response = CompletableDeferred()
            viewModel.getCetExam()
            assertTrue(viewModel.isRefreshing.value)
            assertFalse(assertIs<CetUiState.Success>(viewModel.uiState.value).updating)
            response.complete(updatedExam)
            val refreshed = viewModel.uiState.filterIsInstance<CetUiState.Success>().first { it.exam == updatedExam }
            assertNull(refreshed.cachedAtMillis)
            assertFalse(refreshed.updating)
            assertEquals(updatedExam, reopened.readSavedExam()?.exam)
            assertEquals(0, pdfRequests)

            viewModel.getCetExamPdf()
            runCurrent()
            assertIs<CetUiState.CetPdfUiState.Success>(assertIs<CetUiState.Success>(viewModel.uiState.value).pdfUiState)
            assertEquals(1, pdfRequests)
        } finally {
            model?.viewModelScope?.cancel()
            runCurrent()
            Dispatchers.resetMain()
            database.close()
        }
    }

    private fun exam(name: String, year: Int): CetExam {
        val written = CetExamItem(LocalDate(year, 12, 12), "英语", AmPmMarker.AM)
        val speaking = CetExamItem(LocalDate(year, 11, 21), "英语")
        return CetExam(name, written, written.copy(amPmMarker = AmPmMarker.PM), speaking, speaking, "提醒", "https://example.test/cet.pdf")
    }
}
