package com.wealthorbit.android.importer

import java.io.InputStream
import java.math.BigDecimal

data class ImportedHolding(
    val name: String,
    val kind: String,
    val quantity: String,
    val investedAmount: String,
    val currentValue: String = "",
    val externalId: String = "",
    val isin: String = "",
    val folio: String = "",
)

data class HoldingsImportResult(
    val sourceLabel: String,
    val holdings: List<ImportedHolding>,
)

object HoldingsExcelParser {
    fun parse(input: InputStream, fileName: String = ""): HoldingsImportResult {
        val sheets = XlsxReader.read(input)
        val rows = sheets.flatMap { it.rows }
        parseStocks(rows)?.let { return HoldingsImportResult(sourceLabel(fileName, "stocks"), it) }
        parseFunds(rows)?.let { return HoldingsImportResult(sourceLabel(fileName, "mutual funds"), it) }
        error("This Excel file is not a stocks or mutual funds holdings statement")
    }

    private fun parseStocks(rows: List<List<String>>): List<ImportedHolding>? {
        val headerIndex = rows.indexOfFirst { row ->
            row.any { it.equals("Stock Name", true) } && row.any { it.equals("ISIN", true) }
        }
        if (headerIndex < 0) return null
        val header = rows[headerIndex].map { it.trim() }
        val nameCol = header.indexOfFirst { it.equals("Stock Name", true) }
        val isinCol = header.indexOfFirst { it.equals("ISIN", true) }
        val qtyCol = header.indexOfFirst { it.equals("Quantity", true) }
        val investedCol = header.indexOfFirst { it.equals("Buy value", true) || it.equals("Invested Value", true) }
        val currentCol = header.indexOfFirst { it.equals("Closing value", true) || it.equals("Current Value", true) }
        if (nameCol < 0 || qtyCol < 0 || investedCol < 0) error("The stocks statement is missing quantity or invested value columns")
        return rows.drop(headerIndex + 1).mapNotNull { row ->
            val name = row.getOrNull(nameCol).orEmpty().trim()
            if (name.isBlank() || name.equals("Total", true)) return@mapNotNull null
            val quantity = number(row.getOrNull(qtyCol)) ?: return@mapNotNull null
            val invested = number(row.getOrNull(investedCol)) ?: return@mapNotNull null
            val current = number(row.getOrNull(currentCol))
            ImportedHolding(
                name = name,
                kind = "STOCK",
                quantity = quantity.stripTrailingZeros().toPlainString(),
                investedAmount = invested.stripTrailingZeros().toPlainString(),
                currentValue = current?.stripTrailingZeros()?.toPlainString().orEmpty(),
                isin = row.getOrNull(isinCol).orEmpty().trim(),
            )
        }.ifEmpty { error("No stock holdings were found in this Excel file") }
    }

    private fun parseFunds(rows: List<List<String>>): List<ImportedHolding>? {
        val headerIndex = rows.indexOfFirst { row ->
            row.any { it.equals("Scheme Name", true) } && row.any { it.equals("Invested Value", true) }
        }
        if (headerIndex < 0) return null
        val header = rows[headerIndex].map { it.trim() }
        val nameCol = header.indexOfFirst { it.equals("Scheme Name", true) }
        val folioCol = header.indexOfFirst { it.equals("Folio No.", true) || it.equals("Folio", true) }
        val qtyCol = header.indexOfFirst { it.equals("Units", true) || it.equals("Quantity", true) }
        val investedCol = header.indexOfFirst { it.equals("Invested Value", true) }
        val currentCol = header.indexOfFirst { it.equals("Current Value", true) || it.equals("Closing value", true) }
        if (nameCol < 0 || qtyCol < 0 || investedCol < 0) error("The mutual funds statement is missing units or invested value columns")
        return rows.drop(headerIndex + 1).mapNotNull { row ->
            val name = row.getOrNull(nameCol).orEmpty().trim()
            if (name.isBlank() || name.equals("Total", true)) return@mapNotNull null
            val quantity = number(row.getOrNull(qtyCol)) ?: return@mapNotNull null
            val invested = number(row.getOrNull(investedCol)) ?: return@mapNotNull null
            val current = number(row.getOrNull(currentCol))
            ImportedHolding(
                name = name,
                kind = "MUTUAL_FUND",
                quantity = quantity.stripTrailingZeros().toPlainString(),
                investedAmount = invested.stripTrailingZeros().toPlainString(),
                currentValue = current?.stripTrailingZeros()?.toPlainString().orEmpty(),
                folio = row.getOrNull(folioCol).orEmpty().trim(),
            )
        }.ifEmpty { error("No mutual fund holdings were found in this Excel file") }
    }

    private fun number(raw: String?): BigDecimal? {
        val cleaned = raw.orEmpty().replace(",", "").replace("₹", "").replace("%", "").trim()
        if (cleaned.isBlank() || cleaned.equals("N/A", true)) return null
        return cleaned.toBigDecimalOrNull()
    }

    private fun sourceLabel(fileName: String, kind: String): String =
        fileName.substringAfterLast('/').ifBlank { kind }
}
