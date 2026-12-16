package com.chow.pomegranate.data.local

/**
 * 应用偏好键。
 */
object PreferenceKeys {
    /** 使用本地模拟教务服务。 */
    const val DEMO_MODE = "demo_mode"

    /** 主题模式，取值为 `ThemeMode` 的下标。 */
    const val THEME_MODE = "theme_mode"

    const val APP_LANGUAGE = "app_language"

    /** 课表周次，第 0 周表示开学前一周。 */
    const val WEEK = "week"

    /** 当前周校准值及所在周周一，供跨周自动递增。 */
    const val WEEK_ANCHOR = "academic_week_anchor"

    /** 课表视图，`true` 为日视图，`false` 为周视图。 */
    const val TIMETABLE_DAY_VIEW = "timetable_day_view"

    const val TIMETABLE_WEEK_CARD_STYLE = "timetable_week_card_style"
    const val TIMETABLE_DAY_CARD_STYLE = "timetable_day_card_style"
    const val TIMETABLE_SHOW_SELECTION_BADGE = "timetable_show_selection_badge"
    const val TIMETABLE_SHOW_AUDIT_BADGE = "timetable_show_audit_badge"

    const val EXAM_AUTO_MATCH = "exam_auto_match"
    const val EXAM_SHOW_IMPORTS_WITH_OFFICIAL = "exam_show_imports_with_official"

    /** 课程成绩是否使用紧凑布局。 */
    const val COURSE_GRADES_COMPACT_LAYOUT = "course_grades_compact_layout"

    /** 性别，取值为 `Gender` 的下标。 */
    const val GENDER = "gender"

    /** 校区，取值为 `Campus` 的下标。 */
    const val CAMPUS = "campus"

    /** 手动选择的宿舍，按一卡通账号或演示模式区分。 */
    const val CAMPUS_DORM = "campus_dorm"

    /** 主题色，取值为颜色的十六进制字符串。 */
    const val PRIMARY_COLOR = "primary_color"

    /** 最近打开的模块。 */
    const val LAST_MODULE = "last_module"

    /** 本机头像文件地址；这不是学校账户的远端头像。 */
    const val LOCAL_AVATAR_URI = "local_avatar_uri"

    const val STARTUP_UPDATE_PROMPTS = "startup_update_prompts"
    const val SKIPPED_UPDATE_VERSIONS = "skipped_update_versions"
    const val DEFERRED_UPDATE = "deferred_update"
}
