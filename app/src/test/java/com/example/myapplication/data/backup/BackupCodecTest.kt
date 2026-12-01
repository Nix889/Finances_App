package com.example.myapplication.data.backup

import com.example.myapplication.data.model.Category
import com.example.myapplication.data.model.CategoryBudget
import com.example.myapplication.data.model.Person
import com.example.myapplication.data.model.Subcategory
import com.example.myapplication.data.model.Transaction
import com.example.myapplication.data.model.TransactionType
import com.example.myapplication.data.model.Wallet
import com.example.myapplication.data.model.WalletMonthlyConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class BackupCodecTest {

    private val zone = ZoneId.of("UTC")

    private fun sample(): BackupBundle {
        val wallet = Wallet(id = "w1", name = "Cash", colorHex = "#00FF00", iconName = "Wallet", creationTimestamp = 1_000L)
        val wallet2 = Wallet(id = "w2", name = "Bank", colorHex = "#0000FF", iconName = "Wallet", creationTimestamp = 1_000L)
        val food = Category(id = "c1", name = "Food", iconName = "Restaurant", colorHex = "#FF9800", type = TransactionType.EXPENSE)
        val sub = Subcategory(id = "s1", categoryId = "c1", name = "Groceries")
        val person = Person(id = "p1", name = "Ana", colorHex = "#FF0000")
        val txs = listOf(
            Transaction(
                id = "t1", amount = 12.5, note = "milk, eggs", dateTimestamp = 1_767_225_600_000L, // 2026-01-01T00:00Z
                categoryId = "c1", walletId = "w1", type = TransactionType.EXPENSE, subCategoryId = "s1",
                concept = "Shopping", monthYear = "2026-01"
            ),
            Transaction(
                id = "t2", amount = 40.0, note = "", dateTimestamp = 1_767_312_000_000L, // 2026-01-02
                categoryId = "", toWalletId = "w2", walletId = "w1", type = TransactionType.TRANSFER, concept = "Transfer", monthYear = "2026-01"
            ),
            Transaction(
                id = "t3", amount = 5.0, note = "=HYPERLINK(\"x\")", dateTimestamp = 1_769_904_000_000L, // 2026-02-01
                categoryId = "", walletId = "w1", type = TransactionType.LOAN_GIVEN, personId = "p1", concept = "Loan", monthYear = "2026-02"
            )
        )
        return BackupBundle(
            exportedAt = 123L,
            currencyCode = "EUR",
            wallets = listOf(wallet, wallet2),
            walletConfigs = listOf(WalletMonthlyConfig("w1", "2026-01", 100.0)),
            transactions = txs,
            categories = listOf(food),
            subcategories = listOf(sub),
            persons = listOf(person),
            categoryBudgets = listOf(CategoryBudget("c1", "2026-01", 200.0))
        )
    }

    @Test
    fun `json round trip preserves every table`() {
        val original = sample()
        val restored = BackupCodec.fromJson(BackupCodec.toJson(original))
        assertNotNull(restored)
        assertEquals(original.transactions, restored!!.transactions)
        assertEquals(original.wallets.map { it.id to it.name }, restored.wallets.map { it.id to it.name })
        assertEquals(original.walletConfigs, restored.walletConfigs)
        assertEquals(original.categories, restored.categories)
        assertEquals(original.subcategories, restored.subcategories)
        assertEquals(original.persons, restored.persons)
        assertEquals(original.categoryBudgets, restored.categoryBudgets)
        assertEquals("EUR", restored.currencyCode)
        assertEquals(BACKUP_FORMAT_VERSION, restored.backupVersion)
    }

    @Test
    fun `current format is v7 and transfers keep their destination in toWalletId`() {
        assertEquals(7, BACKUP_FORMAT_VERSION)
        val restored = BackupCodec.fromJson(BackupCodec.toJson(sample()))!!
        val transfer = restored.transactions.single { it.type == TransactionType.TRANSFER }
        assertEquals("w2", transfer.toWalletId)
        assertEquals("", transfer.categoryId)
    }

    @Test
    fun `v2 backup with a transfer stored in categoryId is normalised on read`() {
        val v2 = """
            {"backupVersion":2,"exportedAt":1,"currencyCode":"USD","transactions":[
              {"id":"t1","amount":40.0,"note":"","dateTimestamp":1,"categoryId":"w2","walletId":"w1",
               "type":"TRANSFER","monthYear":"2026-01","concept":"Transfer"},
              {"id":"t2","amount":5.0,"note":"","dateTimestamp":2,"categoryId":"c1","walletId":"w1",
               "type":"EXPENSE","monthYear":"2026-01"}
            ]}
        """.trimIndent()
        val restored = BackupCodec.fromJson(v2)!!
        assertEquals(2, restored.backupVersion)
        val transfer = restored.transactions.single { it.id == "t1" }
        assertEquals("w2", transfer.toWalletId)
        assertEquals("", transfer.categoryId)
        val expense = restored.transactions.single { it.id == "t2" }
        assertNull(expense.toWalletId)
        assertEquals("c1", expense.categoryId)
    }

    private fun v3Json(configs: String) = """
        {"backupVersion":3,"exportedAt":1,"currencyCode":"USD",
         "wallets":[{"id":"w1","name":"Cash","colorHex":"#00FF00","iconName":"Wallet","creationTimestamp":1768435200000}],
         "walletConfigs":[$configs],
         "transactions":[{"id":"t1","amount":100.0,"note":"","dateTimestamp":1768435200000,"categoryId":"c1",
                          "walletId":"w1","type":"INCOME","monthYear":"2026-01"}]}
    """.trimIndent()

    private fun cfg(month: String, value: Double) = """{"walletId":"w1","monthYear":"$month","initialBalance":$value}"""

    @Test
    fun `v3 backup with a derived chain of month rows is reduced to its checkpoint`() {
        val json = v3Json(listOf(cfg("2026-01", 500.0), cfg("2026-02", 600.0), cfg("2026-03", 600.0)).joinToString(","))
        val restored = BackupCodec.fromJson(json)!!
        assertEquals(listOf(WalletMonthlyConfig("w1", "2026-01", 500.0)), restored.walletConfigs)
    }

    @Test
    fun `v3 backup keeps a stored row that the history cannot explain`() {
        val json = v3Json(listOf(cfg("2026-01", 500.0), cfg("2026-02", 600.0), cfg("2026-03", 900.0)).joinToString(","))
        val restored = BackupCodec.fromJson(json)!!
        assertEquals(
            listOf(WalletMonthlyConfig("w1", "2026-01", 500.0), WalletMonthlyConfig("w1", "2026-03", 900.0)),
            restored.walletConfigs
        )
    }

    @Test
    fun `v4 checkpoints are left exactly as stored`() {
        val json = v3Json(listOf(cfg("2026-01", 500.0), cfg("2026-02", 600.0)).joinToString(",")).replace("\"backupVersion\":3", "\"backupVersion\":4")
        assertEquals(2, BackupCodec.fromJson(json)!!.walletConfigs.size)
    }

    @Test
    fun `legacy single-month file is not mistaken for a backup`() {
        assertNull(BackupCodec.fromJson("{\"monthYear\":\"2026-01\",\"wallets\":[]}"))
    }

    @Test
    fun `garbage is not a backup`() {
        assertNull(BackupCodec.fromJson("not json at all"))
        assertNull(BackupCodec.fromJson(""))
    }

    @Test
    fun `csv has header and newest first rows`() {
        val csv = BackupCodec.toCsv(sample(), monthYear = null, zone = zone).trim().lines()
        assertEquals("date,time,type,amount,wallet,category,subcategory,person,concept,note,pot", csv[0])
        assertEquals(4, csv.size)
        assertTrue("newest first", csv[1].startsWith("2026-02-01"))
        assertTrue(csv[3].startsWith("2026-01-01"))
    }

    @Test
    fun `csv can be limited to one month`() {
        val csv = BackupCodec.toCsv(sample(), monthYear = "2026-01", zone = zone).trim().lines()
        assertEquals(3, csv.size)
    }

    @Test
    fun `csv resolves names and shows the destination wallet for transfers`() {
        val lines = BackupCodec.toCsv(sample(), "2026-01", zone).trim().lines()
        val expense = lines.first { it.contains("EXPENSE") }
        assertTrue(expense.contains("Cash,Food,Groceries"))
        assertTrue("comma in note is quoted", expense.contains("\"milk, eggs\""))
        val transfer = lines.first { it.contains("TRANSFER") }
        assertTrue(transfer.contains("Cash,Bank"))
    }

    @Test
    fun `csv neutralises spreadsheet formulas and quotes`() {
        assertEquals("'=1+1", BackupCodec.csvEscape("=1+1"))
        assertEquals("\"say \"\"hi\"\"\"", BackupCodec.csvEscape("say \"hi\""))
        assertEquals("plain", BackupCodec.csvEscape("plain"))
        assertEquals("\"a\nb\"", BackupCodec.csvEscape("a\nb"))
    }

    @Test
    fun `csv amounts are plain decimals and stay numbers`() {
        assertEquals("12.5", BackupCodec.csvAmount(12.5))
        assertEquals("10000000", BackupCodec.csvAmount(10_000_000.0).substringBefore('.'))
        assertTrue("no exponent", !BackupCodec.csvAmount(123_456_789.25).contains('E'))
        assertEquals("-60.0", BackupCodec.csvAmount(-60.0))
    }

    @Test
    fun `a negative adjustment is exported as a number not as text`() {
        val adjustment = com.example.myapplication.data.model.Transaction(
            id = "adj", amount = -60.0, note = "", dateTimestamp = 1_767_225_600_000L, categoryId = "",
            walletId = "w1", type = com.example.myapplication.data.model.TransactionType.ADJUSTMENT, monthYear = "2026-01"
        )
        val base = sample()
        val line = BackupCodec.toCsv(base.copy(transactions = listOf(adjustment)), null, zone).trim().lines()[1]
        assertTrue(line, line.contains(",ADJUSTMENT,-60.0,"))
    }

    @Test
    fun `v2 backup carries wallet flag, pots and entries`() {
        val base = sample()
        val savingsWallet = com.example.myapplication.data.model.Wallet("w3", "Vault", "#000", "Wallet", 1_000L, 0.0, true)
        val pot = com.example.myapplication.data.model.SavingPot(id = "p1", name = "Trip", walletId = "w3", targetAmount = 500.0)
        val entry = com.example.myapplication.data.model.SavingEntry(id = "e1", potId = "p1", amount = 120.0, monthYear = "2026-03")
        val restored = BackupCodec.fromJson(
            BackupCodec.toJson(base.copy(wallets = base.wallets + savingsWallet, savingPots = listOf(pot), savingEntries = listOf(entry)))
        )!!
        assertEquals(listOf(pot), restored.savingPots)
        assertEquals(listOf(entry), restored.savingEntries)
        assertTrue(restored.wallets.first { it.id == "w3" }.isSavings)
        assertEquals(BACKUP_FORMAT_VERSION, restored.backupVersion)
    }

    @Test
    fun `v1 backup without pots still parses with empty pot lists`() {
        val json = "{\"backupVersion\":1,\"exportedAt\":1,\"currencyCode\":\"USD\",\"wallets\":[],\"transactions\":[]}"
        val restored = BackupCodec.fromJson(json)!!
        assertEquals(1, restored.backupVersion)
        assertTrue(restored.savingPots.isEmpty() && restored.savingEntries.isEmpty())
    }

    @Test
    fun `v5 round trip carries recurring rules and their occurrences`() {
        val rule = com.example.myapplication.data.model.RecurringRule(
            id = "r1", type = TransactionType.EXPENSE, amount = 800.0, walletId = "w1", categoryId = "c1",
            concept = "Rent", dayOfMonth = 1, startMonth = "2026-01", endDate = "2026-12-31"
        )
        val occurrence = com.example.myapplication.data.model.RecurringOccurrence(
            "r1", "2026-02", com.example.myapplication.data.model.OccurrenceStatus.ADDED, "rec-r1-2026-02"
        )
        val restored = BackupCodec.fromJson(BackupCodec.toJson(sample().copy(recurringRules = listOf(rule), recurringOccurrences = listOf(occurrence))))!!
        assertEquals(listOf(rule), restored.recurringRules)
        assertEquals(listOf(occurrence), restored.recurringOccurrences)
    }

    @Test
    fun `an older file that still carries the legacy savings lists parses and they are not written back`() {
        val json = "{\"backupVersion\":5,\"exportedAt\":1,\"currencyCode\":\"USD\",\"wallets\":[],\"transactions\":[]," +
            "\"savingGoals\":[{\"id\":\"g1\",\"name\":\"Old\",\"targetAmount\":100.0}]," +
            "\"savingCategories\":[{\"id\":\"sc\",\"name\":\"X\"}],\"monthlySavingTargets\":[],\"savingCategoryBudgets\":[]}"
        val restored = BackupCodec.fromJson(json)!!
        assertEquals(5, restored.backupVersion)
        val written = BackupCodec.toJson(restored)
        assertTrue(!written.contains("savingGoals") && !written.contains("savingCategories"))
    }

    @Test
    fun `v4 backup restores with no recurring rules`() {
        val json = "{\"backupVersion\":4,\"exportedAt\":1,\"currencyCode\":\"USD\",\"wallets\":[],\"transactions\":[]}"
        val restored = BackupCodec.fromJson(json)!!
        assertTrue(restored.recurringRules.isEmpty() && restored.recurringOccurrences.isEmpty())
    }
}
