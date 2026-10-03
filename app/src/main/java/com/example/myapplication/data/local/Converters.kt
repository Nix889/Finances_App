package com.example.myapplication.data.local

import androidx.room.TypeConverter
import com.example.myapplication.data.model.EntrySource
import com.example.myapplication.data.model.OccurrenceStatus
import com.example.myapplication.data.model.PotKind
import com.example.myapplication.data.model.PotRuleType
import com.example.myapplication.data.model.TransactionType

class Converters {
    @TypeConverter
    fun fromTransactionType(value: TransactionType): String {
        return value.name
    }

    @TypeConverter
    fun toTransactionType(value: String): TransactionType {
        return TransactionType.valueOf(value)
    }

    @TypeConverter
    fun fromPotKind(value: PotKind): String = value.name

    @TypeConverter
    fun toPotKind(value: String): PotKind = PotKind.valueOf(value)

    @TypeConverter
    fun fromPotRuleType(value: PotRuleType): String = value.name

    @TypeConverter
    fun toPotRuleType(value: String): PotRuleType = PotRuleType.valueOf(value)

    @TypeConverter
    fun fromOccurrenceStatus(value: OccurrenceStatus): String = value.name

    @TypeConverter
    fun toOccurrenceStatus(value: String): OccurrenceStatus = OccurrenceStatus.valueOf(value)

    @TypeConverter
    fun fromEntrySource(value: EntrySource): String = value.name

    @TypeConverter
    fun toEntrySource(value: String): EntrySource = EntrySource.valueOf(value)
}
