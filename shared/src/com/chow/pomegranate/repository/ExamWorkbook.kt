package com.chow.pomegranate.repository

/** School WPS template: one BIFF8 worksheet with text cells in a regular OLE Workbook stream. */
internal fun readExamRows(file: ByteArray): List<List<String>> {
    val book = file.workbookStream()
    val rows = readTextCells(book)
    return rows.entries.sortedBy { it.key }.map { it.value.toList() }
}

private fun ByteArray.u8(i: Int) = this[i].toInt() and 255
private fun ByteArray.u16(i: Int) = u8(i) or (u8(i + 1) shl 8)
private fun ByteArray.i32(i: Int) = u16(i) or (u16(i + 2) shl 16)

private fun ByteArray.workbookStream(): ByteArray {
    require(size in 512..MAX_SCHOOL_FILE_BYTES && i32(0) == 0xe011cfd0.toInt() && i32(4) == 0xe11ab1a1.toInt())
    require(u16(30) in setOf(9, 12))
    val sector = 1 shl u16(30)
    val count = size / sector - 1
    fun offset(id: Int): Int {
        require(id in 0 until count)
        return (id + 1) * sector
    }
    // The template is small enough for the inline directory of FAT sectors.
    val fats = i32(44)
    require(fats in 1..109)
    val fat = IntArray(fats) { offset(i32(76 + it * 4)) }
    fun stream(first: Int, limit: Int): ByteArray {
        val result = ByteArray(limit)
        var id = first
        var written = 0
        val visited = mutableSetOf<Int>()
        while (id != -2 && written < limit) {
            val start = offset(id)
            require(visited.add(id))
            val length = minOf(sector, limit - written)
            copyInto(result, written, start, start + length)
            written += length
            id = i32(fat[id * 4 / sector] + id * 4 % sector)
        }
        return result.copyOf(written)
    }
    val directory = stream(i32(48), minOf(size, 65536))
    for (entry in directory.indices step 128) {
        if (directory.u8(entry + 66) != 2) continue
        val name = CharArray(8) { directory.u16(entry + it * 2).toChar() }.concatToString()
        if (name == "Workbook" && directory.u16(entry + 64) == 18) {
            val length = directory.i32(entry + 120)
            require(length in 4096..size)
            return stream(directory.i32(entry + 116), length).also { require(it.size == length) }
        }
    }
    error("Missing Workbook")
}

private fun readTextCells(book: ByteArray): Map<Int, Array<String>> {
    val rows = mutableMapOf<Int, Array<String>>()
    var strings = emptyList<String>()
    var sheet = -1
    var pos = 0
    while (pos + 4 <= book.size) {
        val type = book.u16(pos)
        val data = pos + 4
        pos = data + book.u16(pos + 2)
        require(pos <= book.size)
        when (type) {
            0x0085 -> {
                require(sheet == -1)
                sheet = book.i32(data)
            }
            0x00fc -> strings = book.sharedStrings(data, pos)
            0x000a -> if (pos <= sheet) pos = sheet else break
            0x00fd -> {
                require(sheet >= 0 && data > sheet && pos - data == 10)
                val row = book.u16(data)
                val col = book.u16(data + 2)
                require(row < 20000)
                if (col < 8) rows.getOrPut(row) { Array(8) { "" } }[col] = strings[book.i32(data + 6)]
            }
        }
    }
    return rows
}

// SST strings can cross CONTINUE records, with a new character width at each split.
private fun ByteArray.sharedStrings(data: Int, end: Int): List<String> {
    val count = i32(data + 4)
    require(count in 1..50000)
    var pos = data + 8
    var limit = end
    fun advance() {
        require(pos == limit && u16(pos) == 0x003c)
        limit = pos + 4 + u16(pos + 2)
        pos += 4
        require(limit in (pos + 1)..size)
    }
    return List(count) {
        if (pos == limit) advance()
        val length = u16(pos)
        var width = u8(pos + 2)
        pos += 3
        require(length <= 512 && width in 0..1 && pos <= limit)
        buildString {
            repeat(length) {
                if (pos == limit) {
                    advance()
                    width = u8(pos++)
                    require(width in 0..1)
                }
                require(pos + width < limit)
                append((if (width == 1) u16(pos) else u8(pos)).toChar())
                pos += width + 1
            }
        }.trim()
    }
}
