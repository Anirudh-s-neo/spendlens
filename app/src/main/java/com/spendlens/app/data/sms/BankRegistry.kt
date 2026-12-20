package com.spendlens.app.data.sms

import com.spendlens.app.domain.AccountKind

data class Bank(
    val key: String,
    val displayName: String,
    val shortName: String,
    /** Sender-ID cores, already normalised (no operator prefix, no trailing suffix). */
    val senderCores: Set<String>,
    val defaultKind: AccountKind = AccountKind.SAVINGS,
)

/**
 * Indian bank SMS senders arrive as `XX-CORE` or `XX-CORE-S` (e.g. `VM-HDFCBK`,
 * `AD-HDFCBK-S`, `JD-SBIINB-T`), where the two-letter prefix is the telecom
 * operator and varies by circle. [normaliseSender] strips both ends so every
 * variant of a bank collapses to one key.
 */
object BankRegistry {

    val banks: List<Bank> = listOf(
        // ---- Large private banks ------------------------------------------------
        Bank("hdfc", "HDFC Bank", "HDFC", setOf("HDFCBK", "HDFCBN", "HDFCB", "HDFCBANK", "HDFCRD")),
        Bank("icici", "ICICI Bank", "ICICI", setOf("ICICIB", "ICICIT", "ICICIBK", "ICICIBANK", "ICICIC")),
        Bank("axis", "Axis Bank", "Axis", setOf("AXISBK", "AXISBL", "AXISB", "AXISBANK", "AXISCD")),
        Bank("kotak", "Kotak Mahindra Bank", "Kotak", setOf("KOTAKB", "KMBLBK", "KOTAK", "KMBL")),
        Bank("indusind", "IndusInd Bank", "IndusInd", setOf("INDUSB", "INDUSD", "INDUSI")),
        Bank("yes", "Yes Bank", "Yes", setOf("YESBNK", "YESBK", "YESBAN")),
        Bank("idfc", "IDFC First Bank", "IDFC First", setOf("IDFCFB", "IDFCBK", "IDFBNK")),
        Bank("federal", "Federal Bank", "Federal", setOf("FEDBNK", "FEDERAL", "FEDBNKS")),
        Bank("rbl", "RBL Bank", "RBL", setOf("RBLBNK", "RBLBK", "RBLCRD")),
        Bank("bandhan", "Bandhan Bank", "Bandhan", setOf("BANDHN", "BNDHNB", "BANDAN")),
        Bank("dbs", "DBS Bank", "DBS", setOf("DBSBNK", "DIGIBK", "DBSSMS")),

        // ---- Public sector banks ------------------------------------------------
        Bank("sbi", "State Bank of India", "SBI", setOf("SBIINB", "SBIUPI", "ATMSBI", "SBIPSG", "CBSSBI", "SBIBNK")),
        Bank("pnb", "Punjab National Bank", "PNB", setOf("PNBSMS", "PNBBNK", "PNBINB", "PUNBNK")),
        Bank("bob", "Bank of Baroda", "BoB", setOf("BOBSMS", "BOBTXN", "BOBIND", "BOBBNK", "BARBNK")),
        Bank("canara", "Canara Bank", "Canara", setOf("CANBNK", "CANARA", "CANRBK", "CBSCAN")),
        Bank("union", "Union Bank of India", "Union", setOf("UNIONB", "UNIONBK", "UBININ", "UNIBNK")),
        Bank("boi", "Bank of India", "BoI", setOf("BOIIND", "BOINET", "BOIBNK", "BOISMS")),
        Bank("indianbank", "Indian Bank", "Indian Bank", setOf("INDBNK", "INDIANBK", "IBKIMP")),
        Bank("central", "Central Bank of India", "Central", setOf("CENTBK", "CBIIND", "CENTRL")),
        Bank("idbi", "IDBI Bank", "IDBI", setOf("IDBIBK", "IDBIBN", "IDBISMS")),
        Bank("iob", "Indian Overseas Bank", "IOB", setOf("IOBCHN", "IOBIND", "IOBBNK")),
        Bank("uco", "UCO Bank", "UCO", setOf("UCOBNK", "UCOBK", "UCOSMS")),
        Bank("maharashtra", "Bank of Maharashtra", "Maharashtra", setOf("MAHABK", "BOMUPI", "MAHABANK")),
        Bank("psb", "Punjab and Sind Bank", "P and S Bank", setOf("PSBANK", "PSBSMS", "PSBIND")),

        // ---- Regional and old private ---------------------------------------------
        Bank("southindian", "South Indian Bank", "South Indian", setOf("SIBSMS", "SIBLTD", "SIBANK")),
        Bank("karnataka", "Karnataka Bank", "Karnataka", setOf("KARBNK", "KBLBNK", "KTKBNK")),
        Bank("cub", "City Union Bank", "City Union", setOf("CUBANK", "CUBLTD", "CUBSMS")),
        Bank("kvb", "Karur Vysya Bank", "Karur Vysya", setOf("KVBANK", "KVBBNK", "KVBSMS")),
        Bank("jk", "Jammu and Kashmir Bank", "J and K", setOf("JKBANK", "JKBSMS")),
        Bank("tmb", "Tamilnad Mercantile Bank", "TMB", setOf("TMBANK", "TMBLTD")),
        Bank("dhanlaxmi", "Dhanlaxmi Bank", "Dhanlaxmi", setOf("DHNBNK", "DLBSMS")),
        Bank("csb", "CSB Bank", "CSB", setOf("CSBBNK", "CSBANK")),

        // ---- Small finance and payments banks -------------------------------------
        Bank("au", "AU Small Finance Bank", "AU", setOf("AUBANK", "AUSFBL", "AUSFB")),
        Bank("equitas", "Equitas Small Finance Bank", "Equitas", setOf("EQUITAS", "EQSFBL")),
        Bank("ujjivan", "Ujjivan Small Finance Bank", "Ujjivan", setOf("UJJIVN", "UJVNSF")),
        Bank("airtelpb", "Airtel Payments Bank", "Airtel PB", setOf("AIRBNK", "AIRTLB"), AccountKind.WALLET),
        Bank("ippb", "India Post Payments Bank", "IPPB", setOf("IPPBNK", "IPPBSM")),
        Bank("fino", "Fino Payments Bank", "Fino", setOf("FINOPB", "FINOBK")),

        // ---- Foreign banks ----------------------------------------------------------
        Bank("sc", "Standard Chartered", "StanChart", setOf("SCBANK", "SCBIND", "STANC")),
        Bank("hsbc", "HSBC India", "HSBC", setOf("HSBCIN", "HSBCBK", "HSBCBN")),
        Bank("citi", "Citibank", "Citi", setOf("CITIBK", "CITIIN", "CITIBANK")),

        // ---- Credit-card issuers (card, not savings) ----------------------------------
        Bank("sbicard", "SBI Card", "SBI Card", setOf("SBICRD", "SBICARD", "SBICAR"), AccountKind.CARD),
        Bank("bobcard", "BOBCARD", "BOBCARD", setOf("BOBCRD", "BOBCARD", "BOBCRE"), AccountKind.CARD),
        Bank("hdfccard", "HDFC Bank Card", "HDFC Card", setOf("HDFCCC", "HDFCCD"), AccountKind.CARD),
        Bank("icicicard", "ICICI Bank Card", "ICICI Card", setOf("ICICCC", "ICICICC"), AccountKind.CARD),
        Bank("axiscard", "Axis Bank Card", "Axis Card", setOf("AXISCC", "AXISCRD"), AccountKind.CARD),
        Bank("kotakcard", "Kotak Card", "Kotak Card", setOf("KOTAKCC", "KOTAKCRD"), AccountKind.CARD),
        Bank("amex", "American Express", "Amex", setOf("AMEXIN", "AMEX"), AccountKind.CARD),
        Bank("onecard", "OneCard", "OneCard", setOf("ONECRD", "ONECARD"), AccountKind.CARD),
        Bank("bajaj", "Bajaj Finserv", "Bajaj", setOf("BAJAJF", "BAJFIN"), AccountKind.CARD),
        Bank("slice", "Slice", "Slice", setOf("SLICEIT", "SLICE"), AccountKind.CARD),
        Bank("cred", "CRED", "CRED", setOf("CREDCL", "CREDTH"), AccountKind.CARD),

        // ---- UPI apps and wallets -------------------------------------------------------
        Bank("phonepe", "PhonePe", "PhonePe", setOf("PHONPE", "PHONEPE"), AccountKind.WALLET),
        Bank("gpay", "Google Pay", "GPay", setOf("GPAYIN", "GOOGLE", "GPAY"), AccountKind.WALLET),
        Bank("paytm", "Paytm", "Paytm", setOf("PAYTMB", "PTMBNK", "PAYTM", "PYTMPB"), AccountKind.WALLET),
        Bank("amazonpay", "Amazon Pay", "Amazon Pay", setOf("AMZNPAY", "AMZPAY"), AccountKind.WALLET),
        Bank("mobikwik", "MobiKwik", "MobiKwik", setOf("MBKWIK", "MOBIKWIK"), AccountKind.WALLET),
        Bank("fi", "Fi Money", "Fi", setOf("EPIFIB", "FIMONEY"), AccountKind.WALLET),
        Bank("jupiter", "Jupiter", "Jupiter", setOf("JUPITR", "JUPITER"), AccountKind.WALLET),
        Bank("navi", "Navi", "Navi", setOf("NAVIIN", "NAVIAP"), AccountKind.WALLET),
    )

    private val byCore: Map<String, Bank> = buildMap {
        banks.forEach { bank -> bank.senderCores.forEach { put(it, bank) } }
    }

    /** `VM-HDFCBK-S` to `HDFCBK`; `AX-ICICIB` to `ICICIB`; `JM-SBIINB` to `SBIINB`. */
    fun normaliseSender(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val cleaned = raw.uppercase().trim().replace(" ", "")
        val parts = cleaned.split('-').filter { it.isNotBlank() }
        val core = when {
            parts.size >= 2 && parts[0].length <= 2 -> parts[1]
            parts.isNotEmpty() -> parts[0]
            else -> cleaned
        }
        return core.filter { it.isLetterOrDigit() }
    }

    fun lookup(sender: String?): Bank? {
        val core = normaliseSender(sender)
        if (core.isEmpty()) return null
        byCore[core]?.let { return it }
        // Fall back to containment so unlisted circle variants such as
        // `HDFCBKDEL` still resolve to the right bank.
        return banks.firstOrNull { bank ->
            bank.senderCores.any { c -> core.length >= 5 && (core.contains(c) || c.contains(core)) }
        }
    }

    fun byKey(key: String): Bank? = banks.firstOrNull { it.key == key }
}
