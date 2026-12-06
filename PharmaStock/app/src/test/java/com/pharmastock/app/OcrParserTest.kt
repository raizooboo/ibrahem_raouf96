package com.pharmastock.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class OcrParserTest {
    private fun lines(vararg s: String) = s.map { OcrLine(it, 20) }

    @Test fun expMonthYear() = assertEquals(LocalDate.of(2027, 3, 31), OcrParser.findExpiry(listOf("EXP 03/2027")))
    @Test fun expDashShortYear() = assertEquals(LocalDate.of(2027, 3, 31), OcrParser.findExpiry(listOf("EXP: 03-27")))
    @Test fun fullDate() = assertEquals(LocalDate.of(2027, 3, 15), OcrParser.findExpiry(listOf("EXP 15/03/2027")))
    @Test fun iso() = assertEquals(LocalDate.of(2027, 3, 31), OcrParser.findExpiry(listOf("Expiry 2027-03")))
    @Test fun monthName() = assertEquals(LocalDate.of(2027, 3, 31), OcrParser.findExpiry(listOf("EXP MAR 2027")))
    @Test fun ignoresMfg() =
        assertEquals(LocalDate.of(2027, 3, 31), OcrParser.findExpiry(listOf("MFG 03/2024", "EXP 03/2027")))
    @Test fun dateOnNextLine() =
        assertEquals(LocalDate.of(2026, 11, 30), OcrParser.findExpiry(listOf("EXP", "11/2026")))
    @Test fun noDate() = assertNull(OcrParser.findExpiry(listOf("Paracetamol 500 mg")))

    @Test fun biggestPrintIsDrug() {
        val r = OcrParser.parse(listOf(
            OcrLine("PARACETAMOL 500 mg", 80), OcrLine("20 Film Coated Tablets", 20),
            OcrLine("Cairo Pharma Ltd", 18), OcrLine("EXP 03/2027", 15), OcrLine("LOT A1234", 15)))
        assertEquals("Paracetamol", r.nameCandidates.first())
        assertTrue(r.companyCandidates.first().contains("Cairo Pharma"))
        assertEquals(LocalDate.of(2027, 3, 31), r.expiry)
    }

    @Test fun noiseLinesNotDrugs() {
        val r = OcrParser.parse(lines("Keep out of reach of children", "Store below 25 C", "Amoxicillin 250mg"))
        assertEquals("Amoxicillin", r.nameCandidates.first())
    }

    @Test fun invalidMonthRejected() = assertTrue(OcrParser.datesIn("13/2027").isEmpty())
}
