package com.chow.pomegranate.service.extracurricular.demo

import com.chow.pomegranate.service.extracurricular.model.EventState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class MockExtracurricularActivityTest {
    @Test
    fun offlineTranscriptHasBothCompletedAndIncompleteCategories() = runTest {
        val api = MockExtracurricularActivity(0)
        assertEquals(MockExtracurricularActivity.SESSION_ID, api.auth.login("", ""))
        api.auth.restore("ignored-account", "ignored-session")
        val transcript = api.achievement.getTranscript()
        assertEquals(MockExtracurricularActivity.USER_ID, transcript.userId)
        assertEquals(
            listOf("思想引领", "创新创业", "志愿公益", "实践实习", "文体艺术", "技能培训", "菁英成长"),
            transcript.items.map { it.name },
        )
        assertEquals(7, transcript.items.map { it.categoryId }.toSet().size)
        assertTrue(transcript.items.any { it.score >= it.requiredScore })
        assertTrue(transcript.items.any { it.score < it.requiredScore })
        assertTrue(transcript.items.all { it.score == requireNotNull(it.activityScore) + requireNotNull(it.projectScore) })
        val logs = api.achievement.getTranscriptLogs()
        assertEquals(transcript.userId, logs.userId)
        assertTrue(logs.items.size >= 40)
        assertTrue(logs.items.all { it.displayName.isNotBlank() && it.score > 0 })
        val semesterFormat = Regex("""\d{4}～\d{4} 年度第[一二]学期""")
        assertTrue(logs.items.all { it.semester.matches(semesterFormat) })
        assertTrue(logs.items.all { log -> transcript.items.any { it.name == log.category } })
        val events = api.activity.getEvents()
        assertEquals(transcript.items.map { it.name }.toSet(), events.map { it.category }.toSet())
        transcript.items.forEach { grade ->
            val records = logs.items.filter { it.category == grade.name }
            assertEquals(grade.score, records.sumOf { it.score })
            assertEquals(
                grade.activityScore,
                records.filter { it.sourceType == 1 }.sumOf { it.score })
            assertEquals(
                grade.projectScore,
                records.filter { it.sourceType == 2 }.sumOf { it.score })
        }
        logs.items.filter { it.sourceType == 1 }.forEach { log ->
            val event = events.single { it.name == log.activityName }
            assertEquals(event.score, log.score)
            assertTrue(log.time >= event.endTime)
        }
        assertTrue(logs.items.all { it.score % 1.0 == 0.0 })
    }

    @Test
    fun eventsHaveMatchingDetailsAndRespectMyEventState() = runTest {
        val api = MockExtracurricularActivity(0).activity
        val events = api.getEvents()
        assertTrue(events.any { it.isOnline })
        assertTrue(events.any { !it.isOnline })
        events.forEach { basic ->
            val detail = api.getEvent(basic.id)
            assertEquals(basic.name, detail.name)
            assertEquals(basic.category, detail.category)
            assertEquals(basic.score, detail.score)
            assertTrue(detail.description.contains("虚构"))
            assertTrue(detail.peopleLimit >= detail.participantCount)
        }
        val pending = api.getMyEvents(EventState.PendingStart)
        val ongoing = api.getMyEvents(EventState.Ongoing)
        val finished = api.getMyEvents(EventState.Finished)
        assertTrue(pending.size >= 20 && ongoing.size >= 20 && finished.size >= 20)
        assertTrue(pending.all { it.startTime > ongoing.maxOf { it.startTime } })
        assertTrue(finished.all { api.getEvent(it.id).isFinished == true })
        assertTrue(api.getMyEvents(EventState.Enrolled).map { it.id }
            .containsAll(pending.map { it.id }))
        assertFailsWith<IllegalStateException> { api.getEvent(-1) }
    }

    @Test
    fun responseDelayIsCancellableAndDoesNotRequireLogin() = runTest {
        val api = MockExtracurricularActivity()
        val request = async { api.achievement.getTranscript() }
        runCurrent()
        advanceTimeBy(349)
        assertFalse(request.isCompleted)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(request.await().items.isNotEmpty())
        val cancelled = async { api.activity.getEvents() }
        runCurrent()
        cancelled.cancel()
        cancelled.join()
        assertTrue(cancelled.isCancelled)
        assertTrue(api.activity.getEvents().isNotEmpty())
    }
}
