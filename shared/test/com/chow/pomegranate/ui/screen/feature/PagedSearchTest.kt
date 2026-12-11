package com.chow.pomegranate.ui.screen.feature

import androidx.paging.PagingSource
import com.chow.pomegranate.repository.StudyCatalogRepository
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.extracurricular.demo.MockExtracurricularActivity
import com.chow.pomegranate.service.extracurricular.model.EventState
import com.chow.pomegranate.ui.component.StudyRecord
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class PagedSearchTest {
    @Test
    fun eventSearchContinuesAcrossEmptyMatchesAndStopsOnRepeatedPage() = runTest {
        val repository = StudyCatalogRepository(MockAcademicAffairs(0, 0), MockExtracurricularActivity(0))
        val first = repository.myEvents(EventState.Enrolled)
        val second = repository.myEvents(EventState.Enrolled, 2)
        val target = second.first()
        val params = PagingSource.LoadParams.Refresh<Int>(null, 20, false)
        val source = MyEventsSource(first, target.title, { it.id == target.id }) { second }
        val result = assertIs<PagingSource.LoadResult.Page<Int, StudyRecord>>(source.load(params))
        assertEquals(listOf(target), result.data)
        assertEquals(3, result.nextKey)
        val missing = MyEventsSource(first, "missing", { false }) { first }
        assertNull(assertIs<PagingSource.LoadResult.Page<Int, StudyRecord>>(missing.load(params)).nextKey)
    }
}
