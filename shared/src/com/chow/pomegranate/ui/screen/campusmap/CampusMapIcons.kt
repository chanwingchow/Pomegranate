package com.chow.pomegranate.ui.screen.campusmap

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bed
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalLibrary
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SportsBasketball
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Wc
import androidx.compose.ui.graphics.vector.ImageVector

internal val PlaceGroup.icon: ImageVector
    get() = when (this) {
        PlaceGroup.All -> Icons.Rounded.Apps
        PlaceGroup.Study -> Icons.Rounded.School
        PlaceGroup.Housing -> Icons.Rounded.Bed
        PlaceGroup.Dining -> Icons.Rounded.Restaurant
        PlaceGroup.Delivery -> Icons.Rounded.Inventory2
        PlaceGroup.Restrooms -> Icons.Rounded.Wc
        PlaceGroup.Services -> Icons.Rounded.SupportAgent
        PlaceGroup.Sports -> Icons.Rounded.SportsBasketball
        PlaceGroup.Landmarks -> Icons.Rounded.AccountBalance
        PlaceGroup.Transport -> Icons.Rounded.DirectionsBus
    }

internal val CampusPlace.icon: ImageVector
    get() = if (category == "图书馆") Icons.Rounded.LocalLibrary else group.icon
