package com.chow.pomegranate.service.academic.affairs.model

/** 单双周。 */
internal enum class Parity {
    /** 单周 */
    Odd,

    /** 双周 */
    Even,
}

/**
 * 周次解析结果。
 *
 * @property range 周次范围
 * @property parity 单双周限制，`null` 表示每周都上
 */
internal data class WeeksRange(
    val range: IntRange,
    private val parity: Parity?,
) {
    operator fun contains(week: Int): Boolean = week in range && when (parity) {
        Parity.Odd -> week % 2 == 1
        Parity.Even -> week % 2 == 0
        null -> true
    }
}

private val weekSeparators = Regex("""[,，、;；]""")
private const val WEEK_RANGE_SEPARATOR = "[-－–—−~～至到]"
private const val SECTION_NUMBERS = """\s*\d+(?:\s*$WEEK_RANGE_SEPARATOR\s*\d+)*\s*"""
private val weekRangePattern = Regex(
    """(?:第\s*)?(\d+)(?:\s*$WEEK_RANGE_SEPARATOR\s*(?:第\s*)?(\d+))?\s*周?\s*[(（]?\s*([单双])?\s*周?\s*[)）]?""",
)
private val trailingSections = Regex(
    """(?:[\[【]${SECTION_NUMBERS}[\]】]\s*节|[(（]${SECTION_NUMBERS}节\s*[)）])$""",
)

/**
 * 解析教务系统的周次列表，例如 `1-8(周)`、`2,9-15(单)` 或 `1-7周(单)，10-16周(双)`。
 *
 * 每段独立计算单双周。没有可识别的周次时保留课程，避免遗漏缺少周次信息的课次。
 */
internal fun parseWeekRanges(weeksString: String): List<WeeksRange> = weekParts(weeksString).mapNotNull(::parseWeekPart)

/** 只有全部片段都可识别时才按周次比较，保留有未知备注的不同排课。 */
internal fun sameTeachingWeeks(first: String, second: String): Boolean {
    if (first.trim() == second.trim()) return true
    val left = weekParts(first).map(::parseWeekPart)
    val right = weekParts(second).map(::parseWeekPart)
    return null !in left && null !in right && left.toSet() == right.toSet()
}

private fun weekParts(weeksString: String): List<String> {
    val normalized = buildString(weeksString.length) {
        for (char in weeksString) {
            append(when (char) {
                in '０'..'９' -> '0' + (char - '０')
                '\u00a0', '\u3000' -> ' '
                else -> char
            })
        }
    }
    return normalized.split(weekSeparators)
}

private fun parseWeekPart(part: String): WeeksRange? {
    val weekText = part.trim().replace(trailingSections, "").trimEnd()
    val match = weekRangePattern.matchEntire(weekText.trimStart('(', '（').trimStart())
        ?: return null
    val (first, last, parity) = match.destructured
    val start = first.toIntOrNull() ?: return null
    val end = last.ifEmpty { first }.toIntOrNull() ?: return null
    val range = start..end
    return range.takeIf { start > 0 && !it.isEmpty() }?.let { WeeksRange(it, parity.toParity()) }
}

/** 把单双周文本转换为枚举。 */
private fun String.toParity(): Parity? = when (this) {
    "单" -> Parity.Odd
    "双" -> Parity.Even
    else -> null
}
