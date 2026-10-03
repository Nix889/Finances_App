package com.example.myapplication.ui.navigation

sealed class Screen(val route: String) {
    object Home : Screen("home")
    object TransactionEntry : Screen("transaction_entry") {
        const val ARG_ID = "transactionId"
        const val ARG_DUPLICATE_ID = "duplicateId"
        const val ARG_WALLET_ID = "walletId"
        const val ARG_MONTH = "month"
        /**
         * NavHost pattern: every argument is optional, so plain `route` creates, [edit] edits, [duplicate]
         * copies and [history] creates preset to a wallet and month ("yyyy-MM") for entering old transactions.
         */
        const val PATTERN = "transaction_entry?transactionId={transactionId}&duplicateId={duplicateId}&walletId={walletId}&month={month}"
        fun edit(transactionId: String) = "transaction_entry?transactionId=$transactionId"
        fun duplicate(transactionId: String) = "transaction_entry?duplicateId=$transactionId"
        fun history(walletId: String, month: String) = "transaction_entry?walletId=$walletId&month=$month"
    }
    object Statistics : Screen("statistics")
    object CategoryManagement : Screen("category_management")
    object WalletManagement : Screen("wallet_management")
    object WalletHistory : Screen("wallet_history/{walletId}") {
        const val ARG_WALLET_ID = "walletId"
        fun forWallet(walletId: String) = "wallet_history/$walletId"
    }
    object LoanManagement : Screen("loan_management")
    object TransactionList : Screen("transaction_list")
    object Settings : Screen("settings")
}
