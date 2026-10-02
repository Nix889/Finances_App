package com.example.myapplication.ui.navigation

sealed class Screen(val route: String) {
    object Home : Screen("home")
    object TransactionEntry : Screen("transaction_entry") {
        const val ARG_ID = "transactionId"
        const val ARG_DUPLICATE_ID = "duplicateId"
        /** NavHost pattern: both ids are optional, so plain `route` creates, [edit] edits, [duplicate] copies. */
        const val PATTERN = "transaction_entry?transactionId={transactionId}&duplicateId={duplicateId}"
        fun edit(transactionId: String) = "transaction_entry?transactionId=$transactionId"
        fun duplicate(transactionId: String) = "transaction_entry?duplicateId=$transactionId"
    }
    object Statistics : Screen("statistics")
    object CategoryManagement : Screen("category_management")
    object WalletManagement : Screen("wallet_management")
    object LoanManagement : Screen("loan_management")
    object TransactionList : Screen("transaction_list")
    object Settings : Screen("settings")
}
