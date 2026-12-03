package com.chow.pomegranate.ui.screen.campusmap

import androidx.compose.runtime.Composable
import com.chow.pomegranate.Res
import com.chow.pomegranate.campus_map_category_teaching
import com.chow.pomegranate.campus_map_category_dormitory
import com.chow.pomegranate.campus_map_category_faculty_housing
import com.chow.pomegranate.campus_map_category_sports
import com.chow.pomegranate.campus_map_category_landmark
import com.chow.pomegranate.campus_map_category_gate
import com.chow.pomegranate.campus_map_category_canteen
import com.chow.pomegranate.campus_map_category_restroom
import com.chow.pomegranate.campus_map_category_delivery
import com.chow.pomegranate.campus_map_category_service
import com.chow.pomegranate.campus_map_category_dining
import com.chow.pomegranate.campus_map_category_bus
import com.chow.pomegranate.campus_map_category_library
import com.chow.pomegranate.campus_map_category_medical
import com.chow.pomegranate.campus_map_category_shop
import com.chow.pomegranate.i18n.LocalAppLanguage
import org.jetbrains.compose.resources.stringResource

private val categoryResources = mapOf(
    "教学楼" to Res.string.campus_map_category_teaching,
    "宿舍" to Res.string.campus_map_category_dormitory,
    "教师公寓" to Res.string.campus_map_category_faculty_housing,
    "运动场地" to Res.string.campus_map_category_sports,
    "校园地标" to Res.string.campus_map_category_landmark,
    "校门" to Res.string.campus_map_category_gate,
    "食堂" to Res.string.campus_map_category_canteen,
    "卫生间" to Res.string.campus_map_category_restroom,
    "快递" to Res.string.campus_map_category_delivery,
    "校园服务" to Res.string.campus_map_category_service,
    "餐饮" to Res.string.campus_map_category_dining,
    "公交" to Res.string.campus_map_category_bus,
    "图书馆" to Res.string.campus_map_category_library,
    "医疗" to Res.string.campus_map_category_medical,
    "商店" to Res.string.campus_map_category_shop,
)

@Composable
internal fun campusMapCategoryText(category: String): String =
    categoryResources[category]?.let { stringResource(it) } ?: category

@Composable
internal fun CampusPlace.hintText(): String? = hintTranslations[LocalAppLanguage.current.tag] ?: hint
