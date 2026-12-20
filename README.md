# SpendLens

A personal spend-analysis app for Android. It reads the transaction alerts your
banks already send over SMS, sorts them into categories, separates them by
account, and turns them into charts and filters. Nothing is typed in by hand, and
nothing leaves the phone unless you switch on the optional AI categoriser
described under [Privacy](#privacy).

Built as a personal tool and shared as-is. There is no warranty and no support
promise — if it misreads one of your bank's messages, open an issue with the
message text (amounts redacted) and the parser can be taught that format.

---

## Install

**[Download the latest APK](https://github.com/Anirudh-s-neo/spendlens/releases/latest)** — grab
the `.apk` from the release assets and open it on your phone. Android 8.0 or newer.

Releases are signed with a stable key, so an update installs straight over the
previous version. The one exception is v1.0, which was signed with a throwaway
key: if you have it, uninstall before installing anything newer.

Android will warn that the developer is unrecognised. That is expected for an app
installed outside the Play Store — choose **Install anyway**. You may first need
to allow installs from your browser or file manager under *Settings → Apps →
Special access → Install unknown apps*.

On first launch, grant SMS access and choose how far back to scan.

### Building it yourself

Every push is built by GitHub Actions. Open the **Actions** tab, pick the latest
**Build APK** run, and download the `spendlens-release-apk` artifact. Artifacts
expire after 90 days and need you to be signed in to GitHub, which is why tagged
releases exist for sharing.

`spendlens-debug-apk` installs alongside the release build (it uses the `.debug`
application id), which is useful for keeping a working copy while trying a change.

### Why it is not on the Play Store

Google Play prohibits `READ_SMS` for apps in this category, which is why the
commercial apps that did this all shut down. Sideloading is the supported path
here and works indefinitely.

---

## What it does

**Reads your existing alerts.** 55 banks, credit-card issuers and UPI apps are
recognised by sender ID, covering the major public-sector, private, small-finance
and payments banks plus PhonePe, GPay, Paytm, Amazon Pay and others. Sender IDs
arrive with a telecom prefix that varies by circle (`VM-HDFCBK`, `AD-HDFCBK-S`,
`JD-HDFCBK`), so senders are normalised before lookup and every variant collapses
to one bank.

**Separates your accounts automatically.** The account or card last-4 is pulled
from each message and accounts are keyed as `bank:last4:kind`. Your HDFC savings
account, your HDFC credit card and your SBI account become three separate
accounts with their own balances and spend views, discovered from the messages
themselves with nothing to configure.

**Imports history, not just new messages.** Choose how far back to read — 1, 2,
3, 6 or 12 months, or everything — and the inbox is scanned with a progress bar.
Re-scanning is safe: rows are keyed by the message itself, so overlapping imports
insert nothing new.

**Categorises on sight,** across 16 categories using a merchant keyword map tuned
for Indian merchants. Correct a category once and it is stored as a rule for that
merchant and applied to its whole history, past and future.

**Finds recurring payments.** A merchant paid three or more times from one
account, with gaps clustering around a weekly/monthly/quarterly/yearly cadence
and amounts within 15% of the median, is flagged as a series with its next
expected date. Three occurrences is the floor on purpose — two payments a month
apart is a coincidence.

**Budgets** per category with a local notification at 80% and again at 100%. Each
threshold fires once per category per month rather than on every subsequent
transaction.

**Filters** across period (7 presets), account, category, direction, amount range,
free-text search, recurring-only and sort order, with an active-filter count on
the toolbar. One filter object drives every screen, so a filter set in one place
holds everywhere.

**Smart categorisation (optional, off by default).** No keyword list can contain
every local shop. When the offline matcher gives up, SpendLens can ask TypeSafe
AI's **Jev** model to place the transaction. Jev is not a text generator — it
answers a typed `Choice` over the 16 categories and returns a *calibrated
confidence*, which is the reason this is worth doing: below 0.60 the category is
left alone rather than guessed at.

Measured on real messages before any of it was built:

| Merchant | Offline rules | Jev | Confidence |
|---|---|---|---|
| `VASAN EYE CARE` | Other | Health | 1.00 |
| `ANJAPPAR CHETTINAD` | Other | Food | 1.00 |
| `SRI LAKSHMI STORES` | Other | Groceries | 0.67 |
| `Upi-shamini J` (a person) | Other | *left alone* | 0.41 |

Two design notes. **One message per call, not batched** — batching eight into one
request measured *worse* (the grocery shop fell to 0.37 and flipped to the wrong
category), because each message needs its own state, so batching duplicates the
criteria and dilutes attention; the 1.4× saving was not worth it. And **every
verdict is cached as a merchant rule**, so a merchant is asked about once ever.
At roughly $0.000035 a call, a few hundred merchants costs about one cent in
total.

---

## Privacy

There is no account, no sync, no analytics and no crash reporting. Cloud backup
and device-transfer are disabled, so the ledger is never copied into Google
Drive. In normal use nothing is uploaded: messages are read, parsed, and the
result written to a local database.

**One exception, added in v1.2.** *Smart categorisation* sends the text of
transactions it cannot categorise to TypeSafe AI, and it needs the `INTERNET`
permission to do so. It is **off by default** and does nothing until you enter
your own API key; while it is off the app makes no network calls at all.

Versions up to v1.1 shipped without the `INTERNET` permission, which meant data
egress was impossible at the operating-system level rather than merely promised.
**That is no longer true.** The guarantee is now a software one — the feature is
opt-in and inert without a key — which is a weaker claim, and it is stated here
rather than buried because earlier releases said the opposite.

Message text is read, parsed, and the result written to a local Room database.
Clearing app data, or the **Clear all data** button, removes everything; your SMS
inbox is untouched and a re-scan rebuilds the ledger.

---

## Three parsing problems worth knowing about

These are the cases naive SMS parsers get wrong, and each is handled explicitly
with a test covering it:

1. **Balance leakage.** `"Rs.500 debited… Avl Bal Rs.42,318"` must record ₹500,
   not ₹42,318. Every money figure is located, balance figures are identified by
   the cue preceding them and excluded, and the transaction amount is the
   remaining figure nearest the direction verb.

2. **Transfer direction.** `"Rs 500 debited from a/c X and credited to Y"` is a
   debit, while `"Rs 500 credited to your a/c"` is a credit. Whichever verb
   appears *first* wins, which resolves both shapes.

3. **"Credit card" is not a credit.** Card phrases are masked before direction
   detection, so a card purchase is not recorded as income.

OTP, promotional and failed-transaction messages are rejected before any of this;
a message must carry a currency-prefixed amount *and* a direction verb to count.

---

## Design notes

Dark-only, by decision rather than omission. The chart palette was validated
against the actual surface colour (`#15191E`) for lightness band, chroma floor,
adjacent colour-blind separation (ΔE ≥ 8) and 3:1 contrast.

The category breakdown is a **single-colour horizontal bar chart**, not a
12-colour donut. With 12 categories a colour-coded chart cannot work: at
achievable chroma, keeping hues distinguishable for colour-blind readers caps you
at roughly eight (`2·C·sin(180°/N) ≥ 0.15` gives `N ≤ 8`), so the thirteenth
colour is decorative at best and misleading at worst. A single series needs no
colour encoding at all, and the category name sits directly on each row. Only the
stacked monthly trend uses hues, capped at five with everything else folded into
*Other*, and its category-to-colour mapping is computed from all-time totals so
changing a filter never repaints the surviving series.

---

## Tech

Kotlin 2.0 · Jetpack Compose (Material 3) · Room · DataStore · minSdk 26 ·
targetSdk 35. No dependency injection framework and no charting library — the
charts are drawn directly on Compose `Canvas`, which keeps the dependency surface
small and the build reliable.

```
app/src/main/java/com/spendlens/app/
├── data/
│   ├── db/        Room entities, DAOs, converters
│   ├── sms/       BankRegistry, SmsParser, SmsReader, SmsReceiver
│   └── repo/      SpendRepository, RecurringDetector, SettingsStore
├── domain/        Category, Categorizer, Filters, Analytics
├── ui/
│   ├── theme/     Colour and type system
│   ├── components/ Charts, cards, filter sheet
│   └── screens/   Overview, Activity, Insights, Budgets, Accounts, Settings
└── util/          Money, DateUtil, BudgetNotifier
```

Run the parser tests with `./gradlew test`. CI runs them before assembling, so a
parsing regression fails the build rather than shipping.

---

## Known limitations

- **Tuned for Indian bank SMS.** The sender registry and merchant keywords are
  India-specific. Banks elsewhere send far fewer transactional SMS, so coverage
  would be thin without new parser rules.
- **Only what your bank texts you.** No SMS alert means no record. Cash and
  anything missed can be added by hand with the **+** button.
- **Minification is off** for release builds in v1. R8 combined with Room and
  Compose is a classic source of a build that compiles green then crashes on
  device; this is a deliberate trade of APK size for reliability.
- **Release builds are debug-signed** unless you supply a keystore. That is fine
  for sideloading, but successive builds can only upgrade over each other while
  the signing key stays the same. To use your own key, add `keystore.jks` at the
  repository root and set `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.
- **No light theme yet.** A light mode needs its own validated colour steps
  rather than an automatic inversion of the dark ones.
