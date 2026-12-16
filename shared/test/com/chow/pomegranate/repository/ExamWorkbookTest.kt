package com.chow.pomegranate.repository

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails

class ExamWorkbookTest {
    @Test
    fun readsTextAcrossContinuationAndRejectsCyclicFat() {
        // Minimal OLE fixture: sector 0 = FAT, 1 = directory, 2..9 = workbook.
        val file = ByteArray(11 * 512)
        fun put(offset: Int, value: Int, length: Int = 4) {
            repeat(length) { file[offset + it] = (value ushr (8 * it)).toByte() }
        }
        put(0, 0xe011cfd0.toInt())
        put(4, 0xe11ab1a1.toInt())
        put(30, 9, 2)
        put(44, 1)
        put(48, 1)
        put(516, -2)
        for (id in 2..9) put(512 + id * 4, if (id == 9) -2 else id + 1)
        "Workbook".forEachIndexed { i, c -> put(1024 + i * 2, c.code, 2) }
        put(1024 + 64, 18, 2)
        put(1024 + 66, 2, 1)
        put(1024 + 116, 2)
        put(1024 + 120, 4096)

        var pos = 1536
        fun record(type: Int, length: Int, fill: (Int) -> Unit = {}) {
            put(pos, type, 2)
            put(pos + 2, length, 2)
            fill(pos + 4)
            pos += length + 4
        }
        record(0x85, 8) { put(it, 64) }
        record(0xfc, 13) {
            put(it, 1)
            put(it + 4, 1)
            put(it + 8, 2, 2)
            put(it + 10, 1, 1)
            put(it + 11, '课'.code, 2)
        }
        record(0x3c, 3) {
            put(it, 1, 1)
            put(it + 1, '程'.code, 2)
        }
        record(0x0a, 0)
        pos = 1536 + 64
        record(0xfd, 10) { put(it + 2, 1, 2) }
        record(0x0a, 0)
        assertEquals("课程", readExamRows(file).single()[1])
        put(520, 2)
        assertFails { readExamRows(file) }
    }
}
