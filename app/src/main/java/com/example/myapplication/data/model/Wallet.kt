package com.example.myapplication.data.model

import androidx.room.Entity
import androidx.room.Ignore
import androidx.room.PrimaryKey
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import java.util.UUID

@Entity(tableName = "wallets")
@JsonClass(generateAdapter = true)
data class Wallet(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val colorHex: String,
    val iconName: String, // Material Icon name
    val creationTimestamp: Long = System.currentTimeMillis(),
    val initialBalance: Double = 0.0,
    /** A savings wallet can hold saving pots; part of its balance is then "reserved" for them. */
    val isSavings: Boolean = false,
    /** Hidden from the lists where money is moved; its history stays. Only an empty wallet can be archived. */
    val archived: Boolean = false,
    @Ignore
    @Json(name = "balance")
    val legacyBalance: Double = 0.0
) {
    // Secondary constructor for Room to exclude legacyBalance
    constructor(id: String, name: String, colorHex: String, iconName: String, creationTimestamp: Long, initialBalance: Double, isSavings: Boolean, archived: Boolean) :
        this(id, name, colorHex, iconName, creationTimestamp, initialBalance, isSavings, archived, 0.0)
}
