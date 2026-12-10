package com.chow.pomegranate.service.academic.affairs.model

/** 教务查询表单中的选项。显示名称和提交值可能不同。 */
data class AcademicProgramOption(val value: String, val label: String)

data class AcademicProgramSearchOptions(
    val grades: List<AcademicProgramOption>,
    val colleges: List<AcademicProgramOption>,
)

data class AcademicProgramSearchParams(val grade: String, val college: String, val major: String)
