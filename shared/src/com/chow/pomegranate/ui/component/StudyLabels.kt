package com.chow.pomegranate.ui.component

import androidx.compose.runtime.Composable
import com.chow.pomegranate.Res
import com.chow.pomegranate.about_instructor
import com.chow.pomegranate.academic_affairs_system
import com.chow.pomegranate.administrator
import com.chow.pomegranate.assessment
import com.chow.pomegranate.assignment_required
import com.chow.pomegranate.biography
import com.chow.pomegranate.bonus_points
import com.chow.pomegranate.campus
import com.chow.pomegranate.class_group
import com.chow.pomegranate.class_schedule
import com.chow.pomegranate.class_session_index
import com.chow.pomegranate.class_time
import com.chow.pomegranate.classification
import com.chow.pomegranate.classroom
import com.chow.pomegranate.co_organizer
import com.chow.pomegranate.contact_info
import com.chow.pomegranate.contact_phone
import com.chow.pomegranate.course
import com.chow.pomegranate.course_attribute
import com.chow.pomegranate.course_category
import com.chow.pomegranate.course_classification
import com.chow.pomegranate.course_drop_details
import com.chow.pomegranate.course_id
import com.chow.pomegranate.course_information
import com.chow.pomegranate.course_kind
import com.chow.pomegranate.course_name
import com.chow.pomegranate.course_quantity
import com.chow.pomegranate.course_selected
import com.chow.pomegranate.credits
import com.chow.pomegranate.cross_major_courses
import com.chow.pomegranate.cross_year_courses
import com.chow.pomegranate.degree
import com.chow.pomegranate.department
import com.chow.pomegranate.description
import com.chow.pomegranate.drop_type
import com.chow.pomegranate.dropped_at
import com.chow.pomegranate.earned_credits
import com.chow.pomegranate.education_level
import com.chow.pomegranate.elective_category
import com.chow.pomegranate.elective_courses
import com.chow.pomegranate.email
import com.chow.pomegranate.ends_at
import com.chow.pomegranate.enrollment_deadline
import com.chow.pomegranate.ethnicity
import com.chow.pomegranate.event_adviser
import com.chow.pomegranate.event_description
import com.chow.pomegranate.event_points
import com.chow.pomegranate.event_schedule
import com.chow.pomegranate.event_type
import com.chow.pomegranate.events
import com.chow.pomegranate.faculty_position
import com.chow.pomegranate.faculty_profile
import com.chow.pomegranate.final_score
import com.chow.pomegranate.foundation_and_required_courses
import com.chow.pomegranate.gender
import com.chow.pomegranate.general_education_courses
import com.chow.pomegranate.grade_breakdown
import com.chow.pomegranate.hours
import com.chow.pomegranate.in_person
import com.chow.pomegranate.instructor
import com.chow.pomegranate.instructor_message
import com.chow.pomegranate.lab_score
import com.chow.pomegranate.location
import com.chow.pomegranate.major_plan_courses
import com.chow.pomegranate.minimum_semester_points
import com.chow.pomegranate.no
import com.chow.pomegranate.no_seats_left
import com.chow.pomegranate.not_open_yet
import com.chow.pomegranate.note
import com.chow.pomegranate.offering_department
import com.chow.pomegranate.offering_school
import com.chow.pomegranate.office
import com.chow.pomegranate.online
import com.chow.pomegranate.operated_by
import com.chow.pomegranate.organizer
import com.chow.pomegranate.participation_information
import com.chow.pomegranate.periods
import com.chow.pomegranate.phone
import com.chow.pomegranate.planned_courses
import com.chow.pomegranate.point_limit
import com.chow.pomegranate.point_score
import com.chow.pomegranate.points_average
import com.chow.pomegranate.points_awarded_at
import com.chow.pomegranate.points_earned
import com.chow.pomegranate.points_earned_and_required
import com.chow.pomegranate.points_history
import com.chow.pomegranate.points_required
import com.chow.pomegranate.political_affiliation
import com.chow.pomegranate.preferences_submitted
import com.chow.pomegranate.professional_title
import com.chow.pomegranate.project_points
import com.chow.pomegranate.recent_courses
import com.chow.pomegranate.records
import com.chow.pomegranate.registered_and_capacity
import com.chow.pomegranate.registration_status
import com.chow.pomegranate.regular_score
import com.chow.pomegranate.required_credits
import com.chow.pomegranate.research_interests
import com.chow.pomegranate.schedule_conflict_details
import com.chow.pomegranate.score_mark
import com.chow.pomegranate.second_classroom_grades
import com.chow.pomegranate.selected_courses
import com.chow.pomegranate.staff_category
import com.chow.pomegranate.staff_id
import com.chow.pomegranate.starts_at
import com.chow.pomegranate.study_module_overview
import com.chow.pomegranate.teaching_philosophy
import com.chow.pomegranate.time
import com.chow.pomegranate.total_class_hours
import com.chow.pomegranate.training_hours
import com.chow.pomegranate.transcript
import com.chow.pomegranate.wechat
import com.chow.pomegranate.week
import com.chow.pomegranate.weekday
import com.chow.pomegranate.yes
import org.jetbrains.compose.resources.stringResource

// Restored detail routes carry stable field labels. Translate them only when displaying the
// route, so changing languages cannot affect classroom rules, searches, or API comparisons.
private val studyLabels = mapOf(
    "课程信息" to Res.string.course_information,
    "课程编号" to Res.string.course_id,
    "学分" to Res.string.credits,
    "总学时" to Res.string.total_class_hours,
    "课程属性" to Res.string.course_attribute,
    "考核方式" to Res.string.assessment,
    "开课单位" to Res.string.offering_department,
    "模块总览" to Res.string.study_module_overview,
    "课程类别" to Res.string.course_kind,
    "成绩" to Res.string.transcript,
    "第二课堂成绩" to Res.string.second_classroom_grades,
    "成绩构成" to Res.string.grade_breakdown,
    "已获分数 / 要求分数" to Res.string.points_earned_and_required,
    "活动分数" to Res.string.event_points,
    "项目分数" to Res.string.project_points,
    "奖励分数" to Res.string.bonus_points,
    "分数上限" to Res.string.point_limit,
    "学期最低分数" to Res.string.minimum_semester_points,
    "已获分数" to Res.string.points_earned,
    "要求分数" to Res.string.points_required,
    "平均分" to Res.string.points_average,
    "活动" to Res.string.events,
    "记录" to Res.string.records,
    "获取记录" to Res.string.points_history,
    "分类" to Res.string.classification,
    "分数" to Res.string.point_score,
    "获得时间" to Res.string.points_awarded_at,
    "备注" to Res.string.note,
    "线上" to Res.string.online,
    "线下" to Res.string.in_person,
    "联系方式" to Res.string.contact_info,
    "电话" to Res.string.phone,
    "邮箱" to Res.string.email,
    "微信" to Res.string.wechat,
    "教师资料" to Res.string.faculty_profile,
    "工号" to Res.string.staff_id,
    "院系" to Res.string.department,
    "科室" to Res.string.office,
    "职称" to Res.string.professional_title,
    "职务" to Res.string.faculty_position,
    "教职工类别" to Res.string.staff_category,
    "学历" to Res.string.education_level,
    "学位" to Res.string.degree,
    "研究方向" to Res.string.research_interests,
    "性别" to Res.string.gender,
    "政治面貌" to Res.string.political_affiliation,
    "民族" to Res.string.ethnicity,
    "近四学期主讲课程" to Res.string.recent_courses,
    "计划开设课程" to Res.string.planned_courses,
    "关于教师" to Res.string.about_instructor,
    "个人简介" to Res.string.biography,
    "教学理念" to Res.string.teaching_philosophy,
    "寄语" to Res.string.instructor_message,
    "活动安排" to Res.string.event_schedule,
    "开始时间" to Res.string.starts_at,
    "结束时间" to Res.string.ends_at,
    "地点" to Res.string.location,
    "活动类型" to Res.string.event_type,
    "参与信息" to Res.string.participation_information,
    "报名截止" to Res.string.enrollment_deadline,
    "已报名 / 名额" to Res.string.registered_and_capacity,
    "培训学时" to Res.string.training_hours,
    "需要提交作业" to Res.string.assignment_required,
    "主办方" to Res.string.organizer,
    "协办方" to Res.string.co_organizer,
    "管理员" to Res.string.administrator,
    "联系电话" to Res.string.contact_phone,
    "指导教师" to Res.string.event_adviser,
    "活动介绍" to Res.string.event_description,
    "教师" to Res.string.instructor,
    "时间" to Res.string.time,
    "教室" to Res.string.classroom,
    "班级" to Res.string.class_group,
    "学时" to Res.string.hours,
    "平时成绩" to Res.string.regular_score,
    "实验成绩" to Res.string.lab_score,
    "期末成绩" to Res.string.final_score,
    "课程性质" to Res.string.course_category,
    "通选课分类" to Res.string.elective_category,
    "成绩标识" to Res.string.score_mark,
    "选课状态" to Res.string.registration_status,
    "课程分类" to Res.string.course_classification,
    "课程名称" to Res.string.course_name,
    "开课学院" to Res.string.offering_school,
    "已选课程" to Res.string.selected_courses,
    "上课安排" to Res.string.class_schedule,
    "上课时间" to Res.string.class_time,
    "退课时间" to Res.string.dropped_at,
    "退课类型" to Res.string.drop_type,
    "操作者" to Res.string.operated_by,
    "说明" to Res.string.description,
    "周次" to Res.string.week,
    "星期" to Res.string.weekday,
    "节次" to Res.string.periods,
    "冲突说明" to Res.string.schedule_conflict_details,
    "校区" to Res.string.campus,
    "退课详情" to Res.string.course_drop_details,
    "教务系统" to Res.string.academic_affairs_system,
    "课程" to Res.string.course,
    "已获学分" to Res.string.earned_credits,
    "要求学分" to Res.string.required_credits,
    "课程数量" to Res.string.course_quantity,
    "基础与必修课" to Res.string.foundation_and_required_courses,
    "选修课" to Res.string.elective_courses,
    "通识课" to Res.string.general_education_courses,
    "专业计划课" to Res.string.major_plan_courses,
    "跨年级" to Res.string.cross_year_courses,
    "跨专业" to Res.string.cross_major_courses,
    "已提交志愿" to Res.string.preferences_submitted,
    "已选" to Res.string.course_selected,
    "暂未开放" to Res.string.not_open_yet,
    "名额已满" to Res.string.no_seats_left,
    "是" to Res.string.yes,
    "否" to Res.string.no,
)

@Composable
internal fun studyLabel(value: String): String {
    val resource = studyLabels[value]
    if (resource != null) return stringResource(resource)
    val sessionIndex = value.takeIf { it.startsWith("课次 ") }?.removePrefix("课次 ")?.toIntOrNull()
    return if (sessionIndex != null) stringResource(
        Res.string.class_session_index,
        sessionIndex
    ) else value
}
