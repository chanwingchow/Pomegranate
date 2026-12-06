package com.chow.pomegranate.repository

/** 校方资料与校园地图确认的正式楼名对应简称或旧称。 */
private val originalGdufeClassroomAliases = listOf(
    ClassroomReplacementRule(
        "builtin-gdufe-lexue", "乐学楼", "北五", campus = "广州校区",
        sourceUrl = "https://kjxy.gdufe.edu.cn/2024/0529/c4610a192850/page.htm"
    ),
    ClassroomReplacementRule(
        "builtin-gdufe-shangxue", "尚学楼", "北三", campus = "广州校区",
        sourceUrl = "https://mba.gdufe.edu.cn/10486/list.htm"
    ),
    ClassroomReplacementRule(
        "builtin-gdufe-lide", "立德楼", "北二", campus = "广州校区",
        sourceUrl = "https://gsjm.gdufe.edu.cn/2026/1001/c3596a243569/page.htm"
    ),
    ClassroomReplacementRule(
        "builtin-gdufe-boxue", "博学楼", "一教", campus = "广州校区",
        sourceUrl = "https://finance.gdufe.edu.cn/2025/0407/c4344a218042/page.htm"
    ),
    ClassroomReplacementRule(
        "builtin-gdufe-lixue", "励学楼", "一教", campus = "佛山校区",
        sourceUrl = "https://rlzy.gdufe.edu.cn/2025/1018/c7285a228962/page.htm"
    ),
    ClassroomReplacementRule(
        "builtin-gdufe-duxing", "笃行楼", "二教", campus = "佛山校区",
        sourceUrl = "https://rlzy.gdufe.edu.cn/2025/1018/c7285a228962/page.htm"
    ),
    ClassroomReplacementRule(
        "builtin-gdufe-tuoxin", "拓新楼", "实验楼", campus = "佛山校区",
        sourceUrl = "https://rlzy.gdufe.edu.cn/2025/1018/c7285a228962/page.htm"
    ),
)

internal val additionalGdufeClassroomAliases = listOf(
    ClassroomReplacementRule(
        "builtin-gdufe-minxue", "敏学楼", "北四", campus = "广州校区",
        sourceUrl = "https://mapcarta.com/W1257795658"
    ),
    ClassroomReplacementRule(
        "builtin-gdufe-qinxue", "勤学楼（综合楼）", "勤学楼", campus = "广州校区",
        sourceUrl = "https://kjxy.gdufe.edu.cn/2025/0317/c4645a216969/page.htm"
    ),
    ClassroomReplacementRule(
        "builtin-gdufe-shanxue", "善学楼（第二综合楼）", "善学楼", campus = "广州校区",
        sourceUrl = "https://mapcarta.com/W1257805873"
    ),
    ClassroomReplacementRule(
        "builtin-gdufe-zhixue", "致学楼（原第二教学楼）", "致学楼", campus = "广州校区",
        sourceUrl = "https://goetheslz.com/zh-hans/guangzhou/courses/180%E8%AF%BE%E6%97%B6%E8%B6%85%E7%BA%A7%E5%BC%BA%E5%8C%96%E7%8F%AD%EF%BC%88%E9%9D%A2%E6%8E%88%EF%BC%89-2/"
    ),
)

internal val gdufeClassroomAliases = originalGdufeClassroomAliases + additionalGdufeClassroomAliases
internal val builtinNameRules = gdufeClassroomAliases + commonCourseAliases
private val builtinNameRuleIds = builtinNameRules.map { it.id }.toSet()
internal val ClassroomReplacementRule.isBuiltin: Boolean get() = id in builtinNameRuleIds
