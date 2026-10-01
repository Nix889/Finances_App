package com.example.myapplication.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass
import java.util.UUID

@Entity(tableName = "saving_categories")
@JsonClass(generateAdapter = true)
data class SavingCategory(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val iconName: String = "Savings",
    val colorHex: String = "#4CAF50"
)
