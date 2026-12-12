package com.chow.pomegranate.ui.screen.feature

import androidx.paging.PagingSource
import com.chow.pomegranate.repository.TimetableTestSession
import com.chow.pomegranate.repository.memoryAcademicSnapshots
import com.chow.pomegranate.repository.CourseSearchFilters
import com.chow.pomegranate.repository.CourseSelectionRepository
import com.chow.pomegranate.repository.StudyCatalogRepository
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.CourseSelectCategory
import com.chow.pomegranate.service.extracurricular.demo.MockExtracurricularActivity
import com.chow.pomegranate.service.extracurricular.model.EventState
import com.chow.pomegranate.ui.component.StudyRecord
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class PagedSearchTest {
    @Test
    fun switchingAndResettingOnlyAffectsTheTargetCategory() = runTest {
        val repository = CourseSelectionRepository(MockAcademicAffairs(0, 0), TimetableTestSession(), memoryAcademicSnapshots())
        val general = CourseSelectCategory.General
        val cross = CourseSelectCategory.Interprofessional
        val tuesday = CourseSearchFilters(teacher = "王", weekday = 2, filterFull = true)
        val friday = CourseSearchFilters(weekday = 5, filterConflicts = true)
        val state = CourseSelectionUiState.Success(repository.getOverview(), query = "音乐").withFilters(general, tuesday)
        assertEquals(CourseSearchFilters(), state.withFilters(cross).filters)
        val changed = state.withFilters(cross, friday).withFilters(general)
        assertEquals(tuesday, changed.filters)
        assertEquals(friday, changed.filtersFor(cross))
        assertEquals("音乐", changed.query)
        assertFalse(changed.withFilters(general, preferenceMode = true).filters.filterFull)
        val reset = changed.withFilters(general, CourseSearchFilters())
        assertEquals(CourseSearchFilters(), reset.filters)
        assertFalse(reset.filters.filterConflicts)
        assertEquals(friday, reset.withFilters(cross).filters)
        assertEquals(CourseSearchFilters(), reset.withFilters(CourseSelectCategory.Basic, friday).filters)
    }

    @Test
    fun categoriesRestoreTheirOwnResultsAndServerPageOnlyForMatchingFilters() = runTest {
        val repository = CourseSelectionRepository(MockAcademicAffairs(0, 0), TimetableTestSession(), memoryAcademicSnapshots())
        val pages = CourseCategoryPages()
        val general = CourseSelectionUiState.Success(repository.getOverview()).withFilters(CourseSelectCategory.General, CourseSearchFilters(weekday = 2))
        val basic = general.copy(category = CourseSelectCategory.Basic)
        val first = CourseMatches(repository.searchPage("").items, 0, true)
        val second = CourseMatches(repository.searchPage("", page = 1).items, 1, true)
        pages.store(general, first)
        pages.store(basic, CourseMatches(repository.searchPage("", basic.category, page = 2).items, 2, false))
        pages.store(general, second, pages[general])
        assertEquals(1, pages[general]?.lastPage)
        assertEquals((first.items + second.items).distinctBy { it.id }, pages[general]?.items)
        assertEquals(2, pages[basic]?.lastPage)
        assertEquals(false, pages[basic]?.hasMore)
        assertEquals(pages[basic], pages[basic.withFilters(basic.category, CourseSearchFilters())])
        assertNull(pages[general.withFilters(general.category, CourseSearchFilters())])
        assertNull(pages[basic.copy(query = "高数")])
        pages.clear()
        assertNull(pages[basic])
        assertNull(pages[general])
    }

    @Test
    fun findsCoursesEvenWhenOnlyALaterPageMatches() = runTest {
        val repository = CourseSelectionRepository(MockAcademicAffairs(0, 0), TimetableTestSession(), memoryAcademicSnapshots())
        for (category in listOf(CourseSelectCategory.Basic, CourseSelectCategory.Optional)) {
            val target = repository.searchPage("", category, page = 1).items.first()
            val pages = mutableListOf<Int>()
            val results = loadCourseMatches(category, target.name, 0) {
                pages += it
                repository.searchPage("", category, page = it)
            }
            assertEquals(listOf(0, 1), pages)
            assertTrue(results.items.any { it.id == target.id })
        }
    }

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
