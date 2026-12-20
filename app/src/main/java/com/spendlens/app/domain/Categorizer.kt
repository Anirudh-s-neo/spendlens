package com.spendlens.app.domain

/**
 * Assigns a [Category] from the merchant name and message text.
 *
 * Order matters: user-defined merchant rules are applied by the repository
 * *before* this runs, so anything the user has recategorised by hand always wins.
 */
object Categorizer {

    private val RULES: List<Pair<Category, List<String>>> = listOf(
        Category.FOOD to listOf(
            "swiggy", "zomato", "eatfit", "faasos", "box8", "behrouz", "ovenstory",
            "dominos", "pizza", "mcdonald", "kfc", "burger", "subway", "wendys",
            "starbucks", "cafe", "coffee", "chaayos", "chai point", "barista",
            "restaurant", "hotel saravana", "biryani", "dhaba", "bakery", "bakers",
            "haldiram", "wow momo", "barbeque", "bbq", "food", "kitchen", "eatery",
            "dineout", "eazydiner", "baskin", "dunkin", "cream", "juice", "sweets",
        ),
        Category.GROCERIES to listOf(
            "bigbasket", "blinkit", "grofers", "zepto", "dmart", "d mart", "dunzo",
            "jiomart", "more retail", "reliance fresh", "reliance smart", "spencers",
            "nature basket", "licious", "freshtohome", "country delight", "milkbasket",
            "supermarket", "super market", "kirana", "grocery", "provision", "vegetable",
            "amazon fresh", "star bazaar", "ratnadeep", "heritage fresh",
        ),
        Category.TRANSPORT to listOf(
            "uber", "ola", "rapido", "namma yatri", "blusmart", "meru", "quick ride",
            "irctc", "railway", "redbus", "abhibus", "ksrtc", "msrtc", "tsrtc", "apsrtc",
            "metro", "dmrc", "bmrcl", "bmtc", "best bus", "fastag", "toll", "parking",
            "petrol", "fuel", "hpcl", "hp petrol", "iocl", "indian oil", "bharat petroleum",
            "bpcl", "shell", "nayara", "jio bp", "yulu", "bounce", "vogo", "zoomcar",
            "revv", "royal brothers",
        ),
        Category.SHOPPING to listOf(
            "amazon", "amzn", "flipkart", "myntra", "ajio", "nykaa", "meesho", "snapdeal",
            "tatacliq", "tata cliq", "shopsy", "limeroad", "firstcry", "pepperfry",
            "urbanic", "bewakoof", "decathlon", "croma", "reliance digital", "vijay sales",
            "lifestyle", "shoppers stop", "westside", "pantaloons", "max fashion",
            "zara", "h&m", "uniqlo", "levis", "puma", "adidas", "nike", "titan",
            "tanishq", "caratlane", "lenskart", "ikea", "urban ladder", "wakefit",
            "boat", "noise", "apple store", "mi store", "oneplus", "samsung",
        ),
        Category.BILLS to listOf(
            "airtel", "jio", "vodafone", "vi recharge", "bsnl", "idea cellular",
            "act fibernet", "hathway", "tikona", "excitel", "broadband", "wifi",
            "electricity", "bescom", "mseb", "msedcl", "tneb", "kseb", "tsspdcl",
            "apspdcl", "bses", "tata power", "adani electricity", "torrent power",
            "gas", "indane", "hp gas", "bharat gas", "mahanagar gas", "igl",
            "water bill", "municipal", "dth", "tata play", "dish tv", "sun direct",
            "recharge", "postpaid", "prepaid", "bill payment", "billdesk", "bbps",
        ),
        Category.ENTERTAINMENT to listOf(
            "netflix", "spotify", "hotstar", "disney", "prime video", "sonyliv",
            "zee5", "voot", "jiocinema", "jiosaavn", "gaana", "wynk", "youtube premium",
            "bookmyshow", "pvr", "inox", "cinepolis", "carnival cinemas", "cinema",
            "playstation", "xbox", "steam", "nintendo", "epic games", "google play",
            "playstore", "play store", "app store", "itunes", "audible", "kindle", "dream11", "mpl",
        ),
        Category.HEALTH to listOf(
            "apollo", "pharmeasy", "1mg", "tata 1mg", "netmeds", "medplus", "wellness",
            "practo", "cult.fit", "cultfit", "curefit", "gym", "fitness", "hospital",
            "clinic", "diagnostic", "pathology", "lab", "thyrocare", "dr lal",
            "metropolis", "medical", "pharmacy", "chemist", "dental", "optical",
            "max healthcare", "fortis", "manipal", "narayana", "aiims",
        ),
        Category.TRAVEL to listOf(
            "makemytrip", "goibibo", "cleartrip", "yatra", "ixigo", "easemytrip",
            "indigo", "air india", "vistara", "spicejet", "akasa", "airasia",
            "emirates", "lufthansa", "qatar airways", "airlines", "flight",
            "oyo", "treebo", "fabhotels", "airbnb", "booking.com", "agoda",
            "taj hotels", "marriott", "hyatt", "radisson", "lemon tree", "resort",
            "visa fee", "passport", "forex",
        ),
        Category.RENT to listOf(
            "rent", "nobroker", "nestaway", "stanza", "colive", "zolo", "housing",
            "maintenance", "society", "apartment", "landlord", "lease", "brokerage",
        ),
        Category.INVESTMENTS to listOf(
            "zerodha", "groww", "upstox", "angel one", "angelone", "icici direct",
            "hdfc securities", "kotak securities", "5paisa", "dhan", "paytm money",
            "smallcase", "indmoney", "kuvera", "coin", "mutual fund", "mf purchase",
            "sip", "nps", "ppf", "elss", "nifty", "sensex", "demat", "cdsl", "nsdl",
            "bse", "nse", "gold bond", "sgb", "fixed deposit", "recurring deposit",
            "lic", "insurance", "premium", "policybazaar", "term plan",
        ),
        Category.EDUCATION to listOf(
            "udemy", "coursera", "byju", "unacademy", "vedantu", "upgrad", "simplilearn",
            "great learning", "scaler", "newton school", "whitehat", "cuemath",
            "school fee", "college", "university", "tuition", "exam fee", "admission",
            "library", "course", "certification", "duolingo",
        ),
        Category.CASH to listOf(
            "atm", "cash withdrawal", "cash wdl", "cashpoint", "cwd", "nfs atm",
            "atw", "cash deposit",
        ),
        Category.FEES to listOf(
            "service charge", "annual fee", "late fee", "late payment", "penalty",
            "gst", "convenience fee", "processing fee", "sms charge", "amb charge",
            "non-maintenance", "overlimit", "interest charged", "finance charge",
            "atm decline", "cheque bounce", "ecs return", "nach return",
        ),
    )

    private val INCOME_CUES = listOf(
        "salary", "sal cr", "payroll", "stipend", "dividend", "interest credit",
        "int.cr", "refund", "reversal", "cashback", "reimbursement", "bonus",
    )

    private val TRANSFER_CUES = listOf(
        "imps", "neft", "rtgs", "fund transfer", "self transfer", "trf to self",
        "own account", "to your own",
    )

    fun categorise(
        merchant: String?,
        body: String,
        direction: Direction,
        kind: AccountKind,
    ): Category {
        val haystack = buildString {
            append(merchant.orEmpty().lowercase())
            append(' ')
            append(body.lowercase())
        }

        if (direction == Direction.CREDIT) {
            // A credit is income unless it is plainly a transfer between own accounts.
            if (TRANSFER_CUES.any { haystack.contains(it) } && INCOME_CUES.none { haystack.contains(it) }) {
                return Category.TRANSFER
            }
            return Category.INCOME
        }

        // Cash and fees are checked first: an ATM withdrawal at a mall should not
        // be captured by a shopping keyword sitting elsewhere in the message.
        for (category in listOf(Category.CASH, Category.FEES)) {
            val keywords = RULES.first { it.first == category }.second
            if (keywords.any { haystack.contains(it) }) return category
        }

        // Prefer a hit on the merchant name over one anywhere in the body.
        val merchantLower = merchant?.lowercase()
        if (!merchantLower.isNullOrBlank()) {
            RULES.firstOrNull { (_, keywords) -> keywords.any { merchantLower.contains(it) } }
                ?.let { return it.first }
        }

        RULES.firstOrNull { (_, keywords) -> keywords.any { haystack.contains(it) } }
            ?.let { return it.first }

        if (TRANSFER_CUES.any { haystack.contains(it) }) return Category.TRANSFER

        return Category.OTHER
    }
}
