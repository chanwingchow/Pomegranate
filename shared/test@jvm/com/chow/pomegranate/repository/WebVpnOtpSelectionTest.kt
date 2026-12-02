package com.chow.pomegranate.repository

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.chow.pomegranate.data.local.AppDatabase
import com.chow.pomegranate.data.local.OtpAccountEntity
import com.chow.pomegranate.data.local.OtpAccountLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WebVpnOtpSelectionTest {
    @Test
    fun listsAndGeneratesOnlyExistingSixDigitEntriesWithoutRequiringAStudentId() = runBlocking<Unit> {
        val database = Room.inMemoryDatabaseBuilder<AppDatabase>()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        try {
            val repository = OtpAccountRepository(database)
            val entry = OtpAccountEntity(
                issuer = "Campus authentication",
                accountName = "My phone",
                secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ",
            )
            val selected = repository.save(entry)
            val eightDigit = repository.save(entry.copy(accountName = "Eight digits", digits = 8))

            assertEquals(listOf(OtpAccountLabel(selected, entry.issuer, entry.accountName)), repository.observeSixDigitLabels().first())
            assertEquals("287082", repository.sixDigitCode(selected, epochSeconds = 59))
            assertNull(repository.sixDigitCode(eightDigit, epochSeconds = 59))

            repository.deleteAccounts(listOf(selected))
            assertNull(repository.sixDigitCode(selected, epochSeconds = 59))
            assertEquals(emptyList(), repository.observeSixDigitLabels().first())
        } finally {
            database.close()
        }
    }
}
