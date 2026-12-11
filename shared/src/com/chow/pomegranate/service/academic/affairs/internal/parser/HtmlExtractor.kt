package com.chow.pomegranate.service.academic.affairs.internal.parser

import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_table_body_missing
import com.chow.pomegranate.academic_table_missing
import com.chow.pomegranate.i18n.AcademicInputException
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element

/** 按实际表格节点查找，兼容不同引号、独立表头和嵌套表格。缺少目标表格时不能当作空数据覆盖缓存。 */
internal fun requireTableBody(html: String, id: String): Element {
    val table = Ksoup.parse(html).getElementById(id)
    if (table?.tagName() != "table") throw AcademicInputException(Res.string.academic_table_missing, id)
    return table.children().firstOrNull { it.tagName() == "tbody" }
        ?: throw AcademicInputException(Res.string.academic_table_body_missing, id)
}
