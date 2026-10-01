package com.example.myapplication.data.model

import com.squareup.moshi.Json

enum class TransactionType {
    @Json(name = "INCOME")
    INCOME,
    @Json(name = "EXPENSE")
    EXPENSE,
    @Json(name = "TRANSFER")
    TRANSFER,
    @Json(name = "LOAN_GIVEN")
    LOAN_GIVEN,
    @Json(name = "LOAN_TAKEN")
    LOAN_TAKEN,
    @Json(name = "ADJUSTMENT")
    ADJUSTMENT
}
