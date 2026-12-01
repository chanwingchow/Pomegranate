package com.chow.pomegranate.ui.screen.transcript

import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import com.chow.pomegranate.savedStateConfiguration
import com.chow.pomegranate.ui.component.StudyDetailRoute
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.DialogListDetailSceneStrategy
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TranscriptDetailNavigationTest {
    @Test
    fun onlyCourseGradeDetailsUseTheAdaptiveBottomSheet() {
        val provider = entryProvider<NavKey> { transcriptDetailEntries() }
        val course = TranscriptDetailRoute(StudyDetailRoute("grade:1", "数据结构"), "93")
        val level = TranscriptDetailRoute(StudyDetailRoute("level:1", "大学英语四级"), "568")

        val courseMetadata = provider(course).metadata
        val levelMetadata = provider(level).metadata
        assertTrue(
            BottomSheetSceneStrategy.adaptiveDetail()
                .all { (key, value) -> courseMetadata[key] == value })
        assertTrue(
            DialogListDetailSceneStrategy.metadata()
                .all { (key, value) -> levelMetadata[key] == value })
        assertTrue(BottomSheetSceneStrategy.adaptiveDetail().keys.none(levelMetadata::containsKey))
    }

    @Test
    fun selectingAnotherGradeReplacesTheSavedDetailDestination() {
        val backStack = mutableListOf<NavKey>(TranscriptRoute)
        val first = TranscriptDetailRoute(StudyDetailRoute("grade:1", "数据结构"), "93")
        val second =
            TranscriptDetailRoute(StudyDetailRoute("grade:2", "离散数学"), "59", failed = true)

        backStack.openTranscriptDetail(first)
        backStack.openTranscriptDetail(second)
        assertEquals(listOf<NavKey>(TranscriptRoute, second), backStack)

        val json = Json { serializersModule = savedStateConfiguration.serializersModule }
        val serializer = PolymorphicSerializer(NavKey::class)
        assertEquals(
            second,
            json.decodeFromString(serializer, json.encodeToString(serializer, second))
        )
    }
}
