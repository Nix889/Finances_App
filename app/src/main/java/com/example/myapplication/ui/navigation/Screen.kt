package com.example.myapplication.ui.navigation

sealed class Screen(val route: String) {
    object Home : Screen("home")
    object TransactionEntry : Screen("transaction_entry") {
        const val ARG_ID = "transactionId"
        const val ARG_DUPLICATE_ID = "duplicateId"
        const val ARG_WALLET_ID = "walletId"
        const val ARG_MONTH = "month"
        const val ARG_TYPE = "type"
        const val ARG_CATEGORY_ID = "categoryId"
        const val ARG_SUBCATEGORY_ID = "subCategoryId"
        /**
         * NavHost pattern: every argument is optional, so plain `route` creates, [edit] edits, [duplicate]
         * copies, [history] creates preset to a wallet and month ("yyyy-MM") for entering old transactions and
         * [quickPick] creates preset to a type, wallet, category and subcategory.
         */
        const val PATTERN = "transaction_entry?transactionId={transactionId}&duplicateId={duplicateId}&walletId={walletId}&month={month}&type={type}" +
            "&categoryId={categoryId}&subCategoryId={subCategoryId}"
        fun edit(transactionId: String) = "transaction_entry?transactionId=$transactionId"
        fun duplicate(transactionId: String) = "transaction_entry?duplicateId=$transactionId"
        fun history(walletId: String, month: String) = "transaction_entry?walletId=$walletId&month=$month"
        /** Creates a new transaction preset to a type name (`EXPENSE`, `INCOME`, `TRANSFER`). */
        fun quickAdd(type: String) = "transaction_entry?type=$type"
        fun quickPick(type: String, walletId: String, categoryId: String, subCategoryId: String?) = buildString {
            append("transaction_entry?type=$type&walletId=$walletId&categoryId=$categoryId")
            subCategoryId?.let { append("&subCategoryId=$it") }
        }
    }
    object Statistics : Screen("statistics") {
        const val ARG_TAB = "tab"
        /** NavHost pattern: [tab] is the name of a `StatisticsTab` to open first (for example `BUDGETS`). */
        const val PATTERN = "statistics?tab={tab}"
        fun withTab(tab: String) = "statistics?tab=$tab"
    }
    /** The transactions behind a Statistics number: a period (token) plus optional filters. */
    object PeriodTransactions : Screen("period_transactions") {
        const val ARG_PERIOD = "period"
        const val ARG_CATEGORY = "categoryId"
        const val ARG_SUBCATEGORY = "subCategoryId"
        const val ARG_WITHOUT_SUB = "withoutSub"
        const val ARG_TYPE = "type"
        const val ARG_WALLET = "walletId"
        const val PATTERN = "period_transactions?period={period}&categoryId={categoryId}&subCategoryId={subCategoryId}" +
            "&withoutSub={withoutSub}&type={type}&walletId={walletId}"

        fun route(token: String, categoryId: String? = null, subCategoryId: String? = null, withoutSub: Boolean = false, type: String? = null, walletId: String? = null) =
            buildString {
                append("period_transactions?period=").append(token)
                categoryId?.let { append("&categoryId=").append(it) }
                subCategoryId?.let { append("&subCategoryId=").append(it) }
                if (withoutSub) append("&withoutSub=true")
                type?.let { append("&type=").append(it) }
                walletId?.let { append("&walletId=").append(it) }
            }
    }
    object CategoryManagement : Screen("category_management")
    object WalletManagement : Screen("wallet_management")
    object WalletHistory : Screen("wallet_history/{walletId}") {
        const val ARG_WALLET_ID = "walletId"
        fun forWallet(walletId: String) = "wallet_history/$walletId"
    }
    object LoanManagement : Screen("loan_management")
    /** Monthly suggestions; [fromTransaction] opens the form prefilled from a transaction ("Make recurring"). */
    object Recurring : Screen("recurring") {
        const val ARG_FROM_TRANSACTION = "fromTransaction"
        const val PATTERN = "recurring?fromTransaction={fromTransaction}"
        fun fromTransaction(transactionId: String) = "recurring?fromTransaction=$transactionId"
    }
    object TransactionList : Screen("transaction_list")
    object Savings : Screen("savings")
    object Settings : Screen("settings")
}
