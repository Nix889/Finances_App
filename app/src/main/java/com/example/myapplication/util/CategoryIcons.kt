package com.example.myapplication.util

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector

object CategoryIcons {
    val iconList = listOf(
        "Restaurant" to Icons.Default.Restaurant,
        "ShoppingBag" to Icons.Default.ShoppingBag,
        "DirectionsBus" to Icons.Default.DirectionsBus,
        "Home" to Icons.Default.Home,
        "MedicalServices" to Icons.Default.MedicalServices,
        "Movie" to Icons.Default.Movie,
        "Redeem" to Icons.Default.Redeem,
        "Payments" to Icons.Default.Payments,
        "Work" to Icons.Default.Work,
        "School" to Icons.Default.School,
        "FitnessCenter" to Icons.Default.FitnessCenter,
        "Flight" to Icons.Default.Flight,
        "Build" to Icons.Default.Build,
        "ElectricCar" to Icons.Default.ElectricCar,
        "Pets" to Icons.Default.Pets,
        "Spa" to Icons.Default.Spa,
        "LocalCafe" to Icons.Default.LocalCafe,
        "LocalBar" to Icons.Default.LocalBar,
        "Storefront" to Icons.Default.Storefront,
        "Category" to Icons.Default.Category,
        "Savings" to Icons.Default.Savings,
        "Shield" to Icons.Default.Shield
    )

    private val byName: Map<String, ImageVector> by lazy { iconList.toMap() }

    fun getIconByName(name: String): ImageVector = byName[name] ?: Icons.Default.Category
}
