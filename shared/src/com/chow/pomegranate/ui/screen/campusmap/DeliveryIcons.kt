package com.chow.pomegranate.ui.screen.campusmap

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// Simplified wayfinding symbols drawn on a 24-unit grid for small map pins.
internal val CampusPlace.deliveryIcon: ImageVector?
    get() = when (id) {
        "fs-sf", "11711471737" -> DeliveryIcons.sf
        "fs-post", "13566738901" -> DeliveryIcons.post
        "fs-jd" -> DeliveryIcons.jd
        "fs-cainiao" -> DeliveryIcons.cainiao
        "fs-pdd" -> DeliveryIcons.pinduoduo
        "fs-first-courier" -> DeliveryIcons.mama
        "11707875813" -> DeliveryIcons.zto
        else -> null
    }

private object DeliveryIcons {
    val sf = symbol("SF") {
        shape(0xFF181818, "M12 0.5A11.5 11.5 0 1 0 12 23.5A11.5 11.5 0 1 0 12 0.5Z")
        shape(0xFFFFFFFF, "M11 6H7C2 6 2 13 7 13.4L8 13.5Q10 15.4 7 15.4H3.8L5 18H8C13 18 13 11 8 10.8L7 10.7Q5 8.6 8 8.6H11Z")
        shape(0xFFFFFFFF, "M13 6H19.8L21 8.6H16V11H20V13.6H16V18H13Z")
        shape(0xFFE6252B, "M10.5 20H13.5V22H10.5Z")
    }

    val jd = symbol("JD") {
        shape(0xFFE2231A, "M6.7 5H10V14C10 21 1 21 0.5 15L3.5 14Q4 17 6 15.5Q6.7 15 6.7 13Z")
        shape(0xFFE2231A, "M12 5H16C25.5 5 25.5 19 16 19H12ZM15.3 8V16H16C21 16 21 8 16 8Z")
    }

    val post = symbol("ChinaPost") {
        shape(0xFF007B45, "M0 5H17L15 7.5H2ZM2 9H14L12 11.5H4ZM4 13H11L9 15.5H6Z")
        shape(0xFF007B45, "M6 19L18 5H22L18.6 9H24L21.8 11.5H16.5L15.2 13H21L19 15.5H13L10 19Z")
    }

    val cainiao = symbol("Cainiao") {
        shape(0xFF0878FF, "M1 7L10 11L6 3L15 10Q18 4 22 9L19 12Q16 21 7 19L10 16Q4 15 1 7Z")
        shape(0xFFFF8600, "M20 8L24 10L19 12Z")
        shape(0xFFFFFFFF, "M18 8A1 1 0 1 0 18 10A1 1 0 1 0 18 8Z")
    }

    val pinduoduo = symbol("Pinduoduo") {
        shape(0xFFE02020, "M12 22L3 13C-4 6 6 -1 12 6C18 -1 28 6 21 13Z")
        shape(0xFFFFFFFF, "M5 7H9V11H5ZM15 7H19V11H15ZM10 12H14V16H10Z")
    }

    val mama = symbol("MamaStation") {
        shape(0xFFE64282, "M1 10L12 1L23 10H21V20Q21 22 19 22H5Q3 22 3 20V10Z")
        shape(0xFFFFFFFF, "M12 18L7 13C4 9 9 6 12 10C15 6 20 9 17 13Z")
    }

    val zto = symbol("ZTO") {
        shape(0xFF0068BD, "M1 7H8V9L4 15H8V17H0V15L5 9H1ZM9 7H16V9H13.6V17H11.4V9H9Z")
        shape(0xFF0068BD, "M20 7C15 7 15 17 20 17C25 17 25 7 20 7ZM20 9C22 9 22 15 20 15C18 15 18 9 20 9Z")
        shape(0xFF17A7E1, "M1 19Q12 21 23 17Q15 24 1 19Z")
    }

    private fun symbol(name: String, draw: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(draw).build()

    private fun ImageVector.Builder.shape(argb: Long, data: String) {
        addPath(
            pathData = PathParser().parsePathString(data).toNodes(),
            pathFillType = PathFillType.EvenOdd,
            fill = SolidColor(Color(argb)),
        )
    }
}
