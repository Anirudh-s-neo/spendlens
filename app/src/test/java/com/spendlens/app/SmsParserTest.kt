package com.spendlens.app

import com.spendlens.app.data.sms.BankRegistry
import com.spendlens.app.data.sms.SmsParser
import com.spendlens.app.domain.AccountKind
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.Direction
import com.spendlens.app.domain.ParseResult
import com.spendlens.app.domain.SkipReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * These cover the failure modes that actually bite in production: balance figures
 * being read as the amount, transfer messages flipping direction, and "credit card"
 * being mistaken for a credit.
 */
class SmsParserTest {

    private val now = 1_765_000_000_000L

    private fun ok(sender: String, body: String): com.spendlens.app.domain.ParsedTxn {
        val result = SmsParser.parse(sender, body, now)
        assertTrue("expected a parse, got $result", result is ParseResult.Ok)
        return (result as ParseResult.Ok).txn
    }

    private fun skipped(sender: String, body: String): SkipReason {
        val result = SmsParser.parse(sender, body, now)
        assertTrue("expected a skip, got $result", result is ParseResult.Skipped)
        return (result as ParseResult.Skipped).reason
    }

    // ---- Balance must not be mistaken for the amount ---------------------------

    @Test
    fun `available balance is not read as the transaction amount`() {
        val txn = ok(
            "VM-HDFCBK",
            "Rs.500.00 debited from a/c XX1234 on 12-03-26 to VPA swiggy@okaxis. Avl Bal Rs.42,318.55",
        )
        assertEquals(50_000L, txn.amountPaise)
        assertEquals(4_231_855L, txn.balancePaise)
    }

    @Test
    fun `balance stated before the amount still resolves correctly`() {
        val txn = ok(
            "AD-ICICIB",
            "Acct XX8891 debited with INR 1,250.00 on 02-Apr-26; UPI Ref 410293847561. Available Balance is INR 9,80,112.40",
        )
        assertEquals(125_000L, txn.amountPaise)
    }

    @Test
    fun `balance-only alert is skipped rather than invented as a spend`() {
        val reason = skipped(
            "JD-SBIINB",
            "Your A/c XX7721 Avl Bal is Rs.12,500.00 as on 03-Apr-26. -SBI",
        )
        assertEquals(SkipReason.BALANCE_ONLY, reason)
    }

    // ---- Direction ---------------------------------------------------------------

    @Test
    fun `transfer out of your account is a debit even though it mentions credited`() {
        val txn = ok(
            "VM-HDFCBK",
            "Rs 5000 debited from a/c XX1234 and credited to RAHUL SHARMA on 14-Mar-26. Ref 553321",
        )
        assertEquals(Direction.DEBIT, txn.direction)
        assertEquals(500_000L, txn.amountPaise)
    }

    @Test
    fun `money arriving is a credit`() {
        val txn = ok(
            "AX-AXISBK",
            "INR 45,000.00 credited to A/c no. XXXXXX4412 on 01-Apr-26. Info: SALARY MAR. Avl Bal INR 51,200.00",
        )
        assertEquals(Direction.CREDIT, txn.direction)
        assertEquals(4_500_000L, txn.amountPaise)
        assertEquals(Category.INCOME, txn.category)
    }

    @Test
    fun `the word credit inside credit card is not a direction`() {
        val txn = ok(
            "VK-SBICRD",
            "Rs.2,399.00 spent on your SBI Credit Card ending 7781 at AMAZON on 09-Mar-26",
        )
        assertEquals(Direction.DEBIT, txn.direction)
        assertEquals(AccountKind.CARD, txn.accountKind)
        assertEquals("7781", txn.accountLast4)
    }

    // ---- Noise rejection ------------------------------------------------------------

    @Test
    fun `otp messages are rejected`() {
        assertEquals(
            SkipReason.OTP_OR_PROMO,
            skipped("VM-HDFCBK", "123456 is your OTP for a transaction of Rs.4,999 on your card. Do not share it."),
        )
    }

    @Test
    fun `promotional offers are rejected`() {
        assertEquals(
            SkipReason.OTP_OR_PROMO,
            skipped("AD-ICICIB", "You are pre-approved for a personal loan of Rs.5,00,000 at low interest rate. Apply now!"),
        )
    }

    @Test
    fun `failed transactions are not counted as spend`() {
        assertEquals(
            SkipReason.FAILED_OR_DECLINED,
            skipped("VM-HDFCBK", "Your txn of Rs.1,200 at BIGBAZAAR was declined due to insufficient balance."),
        )
    }

    @Test
    fun `non-bank senders are ignored`() {
        assertEquals(
            SkipReason.NOT_A_BANK_SENDER,
            skipped("+919876543210", "Hey, I paid Rs 500 for the dinner, send it across"),
        )
    }

    // ---- Account segregation -----------------------------------------------------------

    @Test
    fun `savings and card on the same bank are different accounts`() {
        val savings = ok("VM-HDFCBK", "Rs.300 debited from a/c XX1234 at UBER on 12-Mar-26")
        val card = ok("VM-HDFCBK", "Rs.300 spent on HDFC Bank Credit Card XX9087 at UBER on 12-Mar-26")
        assertEquals(AccountKind.SAVINGS, savings.accountKind)
        assertEquals(AccountKind.CARD, card.accountKind)
        assertTrue(savings.accountLast4 != card.accountLast4)
    }

    // ---- Sender normalisation -------------------------------------------------------------

    @Test
    fun `operator prefixes and suffixes collapse to one bank`() {
        val variants = listOf("VM-HDFCBK", "AD-HDFCBK-S", "JD-HDFCBK", "HDFCBK", "BZ-HDFCBK-T")
        val keys = variants.map { BankRegistry.lookup(it)?.key }
        assertTrue("all variants should resolve to hdfc, got $keys", keys.all { it == "hdfc" })
    }

    @Test
    fun `registry covers well over twenty five institutions`() {
        assertTrue(BankRegistry.banks.size >= 40)
    }

    // ---- Categorisation ------------------------------------------------------------------

    @Test
    fun `known merchants land in the right category`() {
        assertEquals(Category.FOOD, ok("VM-HDFCBK", "Rs.420 debited from a/c XX1234 to VPA swiggy@okicici on 1-Apr-26").category)
        assertEquals(Category.TRANSPORT, ok("VM-HDFCBK", "Rs.180 debited from a/c XX1234 at UBER INDIA on 1-Apr-26").category)
        assertEquals(Category.CASH, ok("JD-SBIINB", "Rs.2000 withdrawn from ATM at MG ROAD on 1-Apr-26 from a/c XX7721").category)
    }

    @Test
    fun `atm withdrawal at a mall is cash rather than shopping`() {
        // "Cash first" ordering matters: a shopping keyword elsewhere in the text
        // must not outrank the fact that this was an ATM withdrawal.
        val txn = ok("JD-SBIINB", "Rs.5000 withdrawn at ATM PHOENIX MARKETCITY MALL from a/c XX7721 on 2-Apr-26")
        assertEquals(Category.CASH, txn.category)
    }

    // ---- Merchant extraction -------------------------------------------------------------

    @Test
    fun `upi handle becomes a readable merchant name`() {
        val txn = ok("VM-HDFCBK", "Rs.299 debited from a/c XX1234 to VPA netflix@hdfcbank on 5-Apr-26")
        assertNotNull(txn.merchant)
        assertTrue(txn.merchant!!.lowercase().contains("netflix"))
    }

    @Test
    fun `shouted merchant names are title cased`() {
        val txn = ok("VM-HDFCBK", "Rs.1,250 debited from a/c XX1234 at RELIANCE FRESH on 6-Apr-26")
        assertEquals("Reliance Fresh", txn.merchant)
    }

    // ---- Real messages from a live inbox -------------------------------------
    // These five arrived on a real phone and every one of them was mishandled by
    // the first release: BoB writes "Dr."/"Cr." rather than debited/credited, and
    // BOBCARD was missing from the sender registry entirely. Pinned here so the
    // exact wording cannot regress.

    @Test
    fun `real - BOBCARD purchase is a debit, not the credit limit`() {
        val txn = ok(
            "VM-BOBCRD",
            "ALERT: INR 180.00 is spent on your BOBCARD ending 9097 at Upi-shamini J on " +
                "19-12-2026. Available credit limit is Rs 195,963.00, Current outstanding is " +
                "Rs 17,685.11. Not you?  Call 18002090 (toll-free)",
        )
        assertEquals(Direction.DEBIT, txn.direction)
        assertEquals(18_000L, txn.amountPaise)
        assertEquals(AccountKind.CARD, txn.accountKind)
        assertEquals("9097", txn.accountLast4)
    }

    @Test
    fun `real - BoB Dr slash Cr UPI debit to Play Store`() {
        val txn = ok(
            "VM-BOBSMS",
            "Rs.59.00 Dr. from A/C XXXXXX7060 and Cr. to playstore1.bd@axisbank. " +
                "Ref:454111403536. AvlBal:Rs18893.87(2026:12:19 09:44:52). Not you? " +
                "Call 18005700/5000-BOB",
        )
        assertEquals(Direction.DEBIT, txn.direction)
        assertEquals(5_900L, txn.amountPaise)
        assertEquals("7060", txn.accountLast4)
        assertEquals(1_889_387L, txn.balancePaise)
    }

    @Test
    fun `real - BoB Dr slash Cr UPI debit to Amazon`() {
        val txn = ok(
            "VM-BOBSMS",
            "Rs.230.00 Dr. from A/C XXXXXX7060 and Cr. to amzn-djshkjikyzp@rapl. " +
                "Ref:635117268758. AvlBal:Rs18952.87(2026:12:17 10:56:27). Not you? " +
                "Call 18005700/5000-BOB",
        )
        assertEquals(Direction.DEBIT, txn.direction)
        assertEquals(23_000L, txn.amountPaise)
        assertEquals(Category.SHOPPING, txn.category)
    }

    @Test
    fun `real - KVB credit`() {
        val txn = ok(
            "AD-KVBANK",
            "Your a/c XXXXXXXXXXXX8561 is credited Rs. 800.00 from SANGEETHA S on " +
                "18-Dec-2026.info :UPI/P2A/635234212960. Avl Bal INR 1652.89 -KVB",
        )
        assertEquals(Direction.CREDIT, txn.direction)
        assertEquals(80_000L, txn.amountPaise)
        assertEquals("8561", txn.accountLast4)
        assertEquals(165_289L, txn.balancePaise)
    }

    @Test
    fun `real - KVB debit of the same amount is still a debit`() {
        val txn = ok(
            "AD-KVBANK",
            "Your a/c XXXXXXXXXXXX8561 is debited Rs. 800.00 on 19-Dec-2026 to " +
                "anirudhsrk23@okicici info :P2A/635398641737. Avl Bal INR 852.89 " +
                "Not You? call 18005721916-KVB",
        )
        assertEquals(Direction.DEBIT, txn.direction)
        assertEquals(80_000L, txn.amountPaise)
        assertEquals("8561", txn.accountLast4)
        assertEquals(85_289L, txn.balancePaise)
    }

    @Test
    fun `dr does not fire inside ordinary words`() {
        // "address" contains the letters d-r; word boundaries must stop it being
        // read as a debit marker.
        assertEquals(
            SkipReason.NO_DIRECTION,
            skipped("VM-HDFCBK", "Your address for a/c XX1234 was updated. Ref 99881. Rs.0.00"),
        )
    }

    @Test
    fun `amount with no decimal part parses`() {
        assertEquals(75_000L, ok("VM-HDFCBK", "INR 750 debited from a/c XX1234 at CAFE COFFEE DAY").amountPaise)
    }

    @Test
    fun `rupee symbol is accepted`() {
        assertEquals(12_345L, ok("VM-HDFCBK", "₹123.45 debited from a/c XX1234 at ZOMATO on 7-Apr-26").amountPaise)
    }
}
