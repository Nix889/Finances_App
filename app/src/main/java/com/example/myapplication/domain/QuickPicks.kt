package com.example.myapplication.domain

import com.example.myapplication.data.model.FrequentCombo
import com.example.myapplication.data.model.TransactionType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** One tap that fills in type, category, subcategory and wallet; the amount (and note) are still typed. */
data class QuickPick(
    val type: TransactionType,
    val categoryId: String,
    val subCategoryId: String?,
    val walletId: String,
    val pinned: Boolean
) {
    /** Stable identity of the combination, used to pin it. */
    val key: String get() = "${type.name}|$categoryId|${subCategoryId.orEmpty()}|$walletId"
}

private const val KEY_PINS = "pins"
private const val MAX_PICKS = 8

/**
 * The shortcuts offered when registering a transaction: the ones the user pinned first, then the combinations
 * used most lately ([frequent]). Pins are kept in [store] (not part of backups; suggestions rebuild themselves).
 */
class QuickPicks(
    frequent: Flow<List<FrequentCombo>>,
    private val store: KeyValueStore,
    scope: CoroutineScope
) {
    private val pins = MutableStateFlow(readPins())

    val picks: StateFlow<List<QuickPick>> = combine(frequent, pins) { combos, pinned ->
        val pinnedPicks = pinned.map { it.copy(pinned = true) }
        val pinnedKeys = pinnedPicks.map { it.key }.toSet()
        val suggested = combos
            .map { QuickPick(it.type, it.categoryId, it.subCategoryId, it.walletId, pinned = false) }
            .filter { it.key !in pinnedKeys }
        (pinnedPicks + suggested).take(MAX_PICKS)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Pins [pick], or unpins it when it already is. */
    fun togglePin(pick: QuickPick) {
        val current = pins.value
        val next = if (current.any { it.key == pick.key }) current.filterNot { it.key == pick.key } else current + pick.copy(pinned = true)
        pins.value = next
        store.write(mapOf(KEY_PINS to next.joinToString("\n") { it.key }))
    }

    private fun readPins(): List<QuickPick> = store.read(KEY_PINS).orEmpty().lines().mapNotNull { line ->
        val parts = line.split("|")
        if (parts.size != 4) return@mapNotNull null
        val type = TransactionType.entries.firstOrNull { it.name == parts[0] } ?: return@mapNotNull null
        QuickPick(type, parts[1], parts[2].ifEmpty { null }, parts[3], pinned = true)
    }
}
