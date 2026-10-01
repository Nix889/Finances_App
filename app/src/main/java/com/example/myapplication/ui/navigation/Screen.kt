package com.example.myapplication.ui.navigation

sealed class Screen(val route: String) {
    object Home : Screen("home")
    object TransactionEntry : Screen("transaction_entry") {
        const val ARG_ID = "transactionId"
        /** NavHost pattern: the id is optional, so plain `route` creates and [edit] edits. */
        const val PATTERN = "transaction_entry?transactionId={transactionId}"
        fun edit(transactionId: String) = "transaction_entry?transactionId=$transactionId"
    }
    object Statistics : Screen("statistics")
    object CategoryManagement : Screen("category_management")
    object WalletManagement : Screen("wallet_management")
    object LoanManagement : Screen("loan_management")
    object TransactionList : Screen("transaction_list")
}
