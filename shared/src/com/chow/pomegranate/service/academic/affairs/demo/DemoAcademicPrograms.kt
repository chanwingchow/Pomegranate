package com.chow.pomegranate.service.academic.affairs.demo

import com.chow.pomegranate.service.academic.affairs.model.AcademicProgram
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramOption
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramSearchOptions
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramSearchParams

internal class DemoAcademicPrograms(year: Int) {
    private val information = AcademicProgramOption("DEMO-INFO", "信息学院")
    private val design = AcademicProgramOption("DEMO-DESIGN", "设计学院")
    private val computerScience = Major(
        option = AcademicProgramOption("DEMO-CS", "计算机科学与技术"),
        focus = "计算系统设计与数据处理",
        courses = listOf("计算系统基础", "算法实验", "数据库应用", "网络工程实践", "数据可视化"),
    )
    private val majorsByCollege = mapOf(
        information to listOf(
            computerScience,
            Major(
                option = AcademicProgramOption("DEMO-SE", "软件工程"),
                focus = "软件设计与交付",
                courses = listOf("软件需求分析", "应用架构设计", "软件质量验证", "团队开发实践", "系统部署"),
            ),
        ),
        design to listOf(
            Major(
                option = AcademicProgramOption("DEMO-DMT", "数字媒体技术"),
                focus = "交互设计与数字内容制作",
                courses = listOf("图形创作基础", "交互设计实验", "数字影像编辑", "动画制作", "媒体项目实践"),
            ),
        ),
    )

    val options = AcademicProgramSearchOptions(
        grades = (year downTo year - 3).map { AcademicProgramOption(it.toString(), "${it}级") },
        colleges = majorsByCollege.keys.toList(),
    )

    fun own(): AcademicProgram = render(information, computerScience, options.grades.first(), fixedWidths = false)

    fun majors(grade: String, college: String): List<AcademicProgramOption> {
        if (options.grades.none { it.value == grade }) return emptyList()
        return majorsByCollege.entries.firstOrNull { it.key.value == college }
            ?.value.orEmpty().map(Major::option)
    }

    fun search(params: AcademicProgramSearchParams): AcademicProgram {
        val grade = options.grades.firstOrNull { it.value == params.grade }
        val college = options.colleges.firstOrNull { it.value == params.college }
        val major = majorsByCollege[college]?.firstOrNull { it.option.value == params.major }
        if (grade == null || college == null || major == null) return AcademicProgram(MockAcademicAffairs.USER_ID, "")
        return render(college, major, grade, fixedWidths = true)
    }

    private fun render(
        college: AcademicProgramOption,
        major: Major,
        grade: AcademicProgramOption,
        fixedWidths: Boolean,
    ): AcademicProgram {
        val courses = listOf("计算思维", "数学建模入门", "专业写作") + major.courses + "综合项目设计"
        val requirementHeadings = (1..9).joinToString("") { "<th>要求 $it</th>" }
        val matrixRows = courses.mapIndexed { courseIndex, course ->
            val cells = (0..8).joinToString("") { requirement ->
                val support = when ((requirement + courseIndex) % 5) {
                    0 -> "H"
                    1 -> "M"
                    2 -> "L"
                    else -> ""
                }
                "<td>$support</td>"
            }
            "<tr><th scope=\"row\">$course</th>$cells</tr>"
        }.joinToString("\n")
        val planRows = courses.mapIndexed { index, course ->
            val credits = 2 + index % 2
            val lectures = credits * 8
            val category = if (index < 3) "基础课程" else "专业课程"
            """
                <tr><td>DEMO-${index + 1}</td><td>$course</td><td>$category</td><td>必修</td><td>$credits</td>
                <td>${credits * 16}</td><td>$lectures</td><td>$lectures</td><td>${index / 2 + 1}</td><td>项目考核</td></tr>
            """.trimIndent()
        }.joinToString("\n")
        val matrixWidth = if (fixedWidths) " style=\"width: 510pt\"" else ""
        val planWidth = if (fixedWidths) " style=\"width: 620pt\"" else ""

        // Exercise the same layout-table and data-table boundaries as the school reader.
        val html = """
            <html><body><form><div id="mxhDiv"><table width="88%"><tbody>
            <tr><td><table id="nr"><tbody>
                <tr align="center"><td><h1>${major.option.label}专业培养方案（演示）</h1>
                <p>${college.label} · ${grade.label}</p></td></tr>
                <tr><td><p>本方案为虚构数据，仅用于演示。</p>
                <h2>一、培养目标</h2><p>围绕${major.focus}，培养能够分析需求、设计方案并验证结果的学生。</p>
                <h2>二、毕业要求</h2><p>学生应能独立完成专业实践，在团队中清楚记录方案、过程和结果。</p>
                <h2>三、毕业要求与培养目标</h2><p>通过专业课程、团队项目和毕业设计评价学生对培养目标的达成情况。</p>
                <h2>四、专业核心课程</h2><p>${major.courses.joinToString("、")}。</p>
                <h2>五、标准修业年限</h2><p>本方案按四学年安排。</p>
                <h2>六、授予学位</h2><p>学位审核包括课程、实践与毕业项目三部分。</p>
                <h2>七、课程体系及相应学分占比</h2>
                <table><tr><th>课程模块</th><th>示例学分</th></tr>
                <tr><td>通识教育</td><td>40</td></tr><tr><td>专业课程</td><td>82</td></tr>
                <tr><td>实践教学</td><td>30</td></tr></table>
                <h2>八、修读要求</h2><p>示例毕业要求为 152 学分。学生还需提交一项能展示方案设计与验证过程的综合项目。</p>
                <h2>九、课程设置对毕业要求支撑矩阵</h2>
                <table$matrixWidth><tr><th>课程</th>$requirementHeadings</tr>$matrixRows</table>
                <p>H、M、L 分别表示高、中、低支撑。</p></td></tr>
            </tbody></table></td></tr>
            <tr><td><h2>课程教学计划</h2>
                <table id="mxh"$planWidth><tr><th>课程编号</th><th>课程名称</th><th>课程类别</th><th>课程性质</th>
                <th>学分</th><th>总学时</th><th>理论学时</th><th>实践学时</th><th>建议学期</th><th>考核方式</th></tr>
                $planRows</table></td></tr>
            </tbody></table></div></form></body></html>
        """.trimIndent()
        return AcademicProgram(MockAcademicAffairs.USER_ID, html)
    }

    private data class Major(val option: AcademicProgramOption, val focus: String, val courses: List<String>)
}
