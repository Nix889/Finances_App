package com.example.myapplication.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.domain.QuickPick

/** "Food - Lunch" (just "Food" for the default General subcategory). */
fun quickPickLabel(pick: QuickPick, categories: List<Category>, subcategories: List<Subcategory>): String? {
    val category = categories.find { it.id == pick.categoryId } ?: return null
    val sub = subcategories.find { it.id == pick.subCategoryId }?.takeIf { it.name != "General" }
    return if (sub == null) category.name else "${category.name} · ${sub.name}"
}

/**
 * Shortcuts that fill in category, subcategory and wallet at once. Tap to use one, hold to pin it (pinned ones
 * stay first). Picks whose category or wallet no longer exists are left out.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun QuickPickRow(
    picks: List<QuickPick>,
    categories: List<Category>,
    subcategories: List<Subcategory>,
    wallets: List<Wallet>,
    onPick: (QuickPick) -> Unit,
    onTogglePin: (QuickPick) -> Unit,
    modifier: Modifier = Modifier
) {
    val shown = picks.mapNotNull { pick ->
        val label = quickPickLabel(pick, categories, subcategories) ?: return@mapNotNull null
        val wallet = wallets.find { it.id == pick.walletId } ?: return@mapNotNull null
        Triple(pick, label, wallet.name)
    }
    if (shown.isEmpty()) return
    LazyRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(shown, key = { it.first.key }) { (pick, label, walletName) ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = if (pick.pinned) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier
                    .combinedClickable(onClick = { onPick(pick) }, onLongClick = { onTogglePin(pick) })
                    .semantics { onLongClick(label = if (pick.pinned) "Unpin" else "Pin") { onTogglePin(pick); true } }
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (pick.pinned) {
                        Icon(Icons.Default.PushPin, contentDescription = "Pinned", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(6.dp))
                    }
                    Column {
                        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(walletName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
}
