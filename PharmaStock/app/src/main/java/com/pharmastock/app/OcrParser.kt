package com.pharmastock.app

import java.time.LocalDate
import java.time.YearMonth

/** A recognised text line plus its height in pixels (taller text = more likely the drug name). */
data class OcrLine(val text: String, val height: Int)

data class ScanResult(
    val nameCandidates: List<String>,
    val companyCandidates: List<String>,
    val expiry: LocalDate?,
)

/** Pure Kotlin (no Android deps) so it can be unit tested on the JVM. */
object OcrParser {
    private val months = listOf("JAN","FEB","MAR","APR","MAY","JUN","JUL","AUG","SEP","OCT","NOV","DEC")
    private val expKey = Regex("(EXP|EXPIRY|EXPIRES|USE\\s*BEFORE|BEST\\s*BEFORE|BB|E\\.?D)", RegexOption.IGNORE_CASE)
    private val mfgKey = Regex("(MFG|MFD|MANUF|PROD|DOM)", RegexOption.IGNORE_CASE)

    private val numDate = Regex("(?<!\\d)(?:(\\d{1,2})[/\\-. ])?(\\d{1,2})[/\\-. ](\\d{4}|\\d{2})(?!\\d)")
    private val isoDate = Regex("(?<!\\d)(\\d{4})[/\\-.](\\d{1,2})(?:[/\\-.](\\d{1,2}))?(?!\\d)")
    private val monDate = Regex("(?<![A-Z])(${months.joinToString("|")})[A-Z]*[ ./\\-,]*(\\d{4}|\\d{2})(?!\\d)", RegexOption.IGNORE_CASE)

    /** All dates found in one chunk of text. Month-only dates resolve to the last day of the month. */
    fun datesIn(s: String): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        val used = mutableListOf<IntRange>()
        fun free(r: IntRange) = used.none { it.first <= r.last && r.first <= it.last }
        fun year(y: String) = if (y.length == 2) 2000 + y.toInt() else y.toInt()
        fun ym(y: Int, m: Int, d: Int?): LocalDate? {
            if (m !in 1..12 || y !in 2000..2100) return null
            val last = YearMonth.of(y, m).lengthOfMonth()
            return if (d == null) LocalDate.of(y, m, last) else if (d in 1..last) LocalDate.of(y, m, d) else null
        }
        for (m in isoDate.findAll(s)) if (free(m.range)) {
            ym(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toIntOrNull())?.let { out += it; used += m.range }
        }
        for (m in monDate.findAll(s.uppercase())) if (free(m.range)) {
            val mi = months.indexOf(m.groupValues[1].uppercase()) + 1
            ym(year(m.groupValues[2]), mi, null)?.let { out += it; used += m.range }
        }
        for (m in numDate.findAll(s)) if (free(m.range)) {
            val a = m.groupValues[1]; val b = m.groupValues[2].toInt(); val y = year(m.groupValues[3])
            val d = if (a.isEmpty()) ym(y, b, null) else ym(y, b, a.toInt())   // dd/mm/yyyy or mm/yyyy
            d?.let { out += it; used += m.range }
        }
        return out
    }

    /** Prefer dates that follow an EXP keyword, ignore those following MFG, else take the latest date. */
    fun findExpiry(lines: List<String>): LocalDate? {
        val keyed = mutableListOf<LocalDate>()
        val loose = mutableListOf<LocalDate>()
        for ((i, line) in lines.withIndex()) {
            val e = expKey.find(line)
            if (e != null) {
                val tail = line.substring(e.range.last + 1)
                val d = datesIn(tail).ifEmpty { lines.getOrNull(i + 1)?.let { datesIn(it) } ?: emptyList() }
                keyed += d
            } else if (!mfgKey.containsMatchIn(line)) loose += datesIn(line)
        }
        return keyed.maxOrNull() ?: loose.maxOrNull()
    }

    private val noise = Regex(
        "(EXP|MFG|MFD|LOT|BATCH|B\\.?NO|PRICE|STORE|STORAGE|KEEP|TABLET|CAPSULE|SYRUP|INJECTION|FILM|COATED|" +
        "EACH|CONTAINS|DOSE|WARNING|READ|LEAFLET|CHILDREN|PRESCRIPTION|ORAL|USE|MADE|PACK|STRIP|BOTTLE|REG|" +
        "TEMPERATURE|LIGHT|MOISTURE|INDICATIONS|DIRECTIONS)", RegexOption.IGNORE_CASE)
    private val companyKey = Regex(
        "(PHARMA|PHARMACEUTICAL|LABORATOR|LABS?\\b|LTD|LIMITED|INC\\b|CO\\.|GMBH|INDUSTRIES|MANUFACTURED BY|MFG\\. BY|CORP|S\\.?A\\.?\\b|HEALTHCARE|BIOTECH)",
        RegexOption.IGNORE_CASE)
    private val doseTail = Regex("\\s*\\d+([.,]\\d+)?\\s*(mg|mcg|µg|g|ml|iu|%).*$", RegexOption.IGNORE_CASE)

    fun parse(lines: List<OcrLine>): ScanResult {
        val expiry = findExpiry(lines.map { it.text })

        val company = lines.map { it.text.trim() }
            .filter { companyKey.containsMatchIn(it) && it.length in 4..48 }
            .map { it.replace(Regex("(?i)^(manufactured|mfg\\.?|made)\\s*by[:\\s]*"), "") }
            .distinct().take(3)

        val names = lines
            .map { OcrLine(doseTail.replace(it.text.trim(), "").trim(' ', '-', ',', '.', ':'), it.height) }
            .filter { l ->
                l.text.length in 4..32 &&
                l.text.count { it.isLetter() } >= l.text.length * 0.8 &&
                !noise.containsMatchIn(l.text) && !companyKey.containsMatchIn(l.text) &&
                datesIn(l.text).isEmpty()
            }
            .sortedByDescending { it.height }          // biggest print on the box is usually the drug
            .map { it.text.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar(Char::uppercase) } }
            .distinct().take(4)

        return ScanResult(names, company, expiry)
    }
}
