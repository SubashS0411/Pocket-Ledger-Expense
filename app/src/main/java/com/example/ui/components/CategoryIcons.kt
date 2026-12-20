package com.example.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Commute
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.DinnerDining
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fastfood
import androidx.compose.material.icons.outlined.FreeBreakfast
import androidx.compose.material.icons.outlined.LunchDining
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.ui.graphics.vector.ImageVector

object CategoryIcons {
    fun resolve(iconKey: String?): ImageVector = when (iconKey) {
        "bus" -> Icons.Outlined.DirectionsBus
        "commute" -> Icons.Outlined.Commute
        "food" -> Icons.Outlined.Restaurant
        "breakfast" -> Icons.Outlined.FreeBreakfast
        "lunch" -> Icons.Outlined.LunchDining
        "snacks" -> Icons.Outlined.Fastfood
        "dinner" -> Icons.Outlined.DinnerDining
        "school" -> Icons.Outlined.School
        "copy" -> Icons.Outlined.ContentCopy
        "print" -> Icons.Outlined.Print
        "edit" -> Icons.Outlined.Edit
        "bag" -> Icons.Outlined.ShoppingBag
        "phone" -> Icons.Outlined.PhoneAndroid
        "wallet" -> Icons.Outlined.AccountBalanceWallet
        else -> Icons.Outlined.Category
    }

    val customCategoryChoices: List<Pair<String, String>> = listOf(
        "category" to "General",
        "wallet" to "Wallet",
        "school" to "Study",
        "food" to "Food",
        "bus" to "Travel",
        "bag" to "Shopping",
        "phone" to "Mobile",
        "edit" to "Notes",
        "print" to "Print"
    )
}
