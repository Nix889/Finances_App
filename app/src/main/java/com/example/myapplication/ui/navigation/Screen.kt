package com.example.myapplication.ui.navigation

sealed class Screen(val route: String) {
    object Home : Screen("home")
    object WalletList : Screen("wallet_list")
    object TransactionEntry : Screen("transaction_entry")
    object Statistics : Screen("statistics")
    object CategoryManagement : Screen("category_management")
    object WalletManagement : Screen("wallet_management")
    object LoanManagement : Screen("loan_management")
    object TransactionList : Screen("transaction_list")
}
