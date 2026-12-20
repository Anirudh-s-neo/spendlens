package com.spendlens.app.data.ai

import android.util.Log
import com.spendlens.app.domain.Category
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Works out a category for a merchant name using TypeSafe AI's Jev model.
 *
 * **Only the merchant name is sent.** Never the amount, the account number, the
 * balance, the reference, or the message text. That is not only the private
 * choice but the accurate one: measured over ten real merchants, name-only
 * scored 10/10 against 10/10 for the full message while raising confidence
 * (a payment to a person went 0.55 -> 1.00, an unlisted grocer 0.66 -> 0.87).
 * Bank boilerplate was diluting the signal.
 *
 * Jev is not a text generator - it answers a typed `Choice` over the category
 * list with a calibrated confidence, which is what lets the caller refuse to
 * guess. One name per call: batching several measured worse.
 */
class JevClient(
    private val apiKey: String,
    private val model: String = DEFAULT_MODEL,
    private val baseUrl: String = DEFAULT_BASE_URL,
) {

    data class Verdict(
        val category: Category,
        val confidence: Double,
        val inputTokens: Int,
    )

    sealed interface Result {
        data class Ok(val verdict: Verdict) : Result
        /** Retrying will not help: bad key, malformed request. */
        data class Fatal(val message: String) : Result
        /** Transient: offline, rate-limited, server error. */
        data class Retryable(val message: String) : Result
    }

    /** [merchant] is the only thing that leaves the device. */
    suspend fun classify(merchant: String): Result = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("state", JSONObject().put("paid_to", merchant))
            put("model", model)
            put("questions", buildQuestions())
        }.toString()

        var connection: HttpURLConnection? = null
        try {
            connection = (URL("$baseUrl$SYSTEM_ONE_PATH").openConnection() as HttpsURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "SpendLens")
            }
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val status = connection.responseCode
            if (status !in 200..299) {
                val error = connection.errorStream?.bufferedReader()
                    ?.use(BufferedReader::readText).orEmpty().take(160)
                return@withContext when (status) {
                    401, 403 -> Result.Fatal("API key rejected")
                    400, 422 -> Result.Fatal("Request rejected: $error")
                    429 -> Result.Retryable("Rate limited")
                    in 500..599 -> Result.Retryable("Service unavailable")
                    else -> Result.Retryable("HTTP $status")
                }
            }

            val text = connection.inputStream.bufferedReader().use(BufferedReader::readText)
            parse(text)?.let { Result.Ok(it) } ?: Result.Fatal("Unexpected response")
        } catch (e: Exception) {
            Log.w(TAG, "classify failed", e)
            Result.Retryable(e.message ?: "network error")
        } finally {
            connection?.disconnect()
        }
    }

    private fun parse(json: String): Verdict? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val choice = root.optJSONObject("answers")?.optJSONObject(Q_CATEGORY) ?: return null
        val name = choice.optString("choice").takeIf { it.isNotBlank() } ?: return null
        // An unrecognised label from a newer model must read as "no answer", not
        // silently become OTHER at high confidence.
        val category = Category.entries.firstOrNull { it.name == name } ?: return null
        return Verdict(
            category = category,
            confidence = choice.optDouble("confidence", 0.0),
            inputTokens = root.optJSONObject("usage")?.optInt("input_tokens", 0) ?: 0,
        )
    }

    private fun buildQuestions(): JSONObject {
        val criteria = JSONObject()
        CATEGORY_CRITERIA.forEach { (category, description) ->
            criteria.put(category.name, description)
        }
        return JSONObject().put(
            Q_CATEGORY,
            JSONObject().apply {
                put("type", "choice")
                put(
                    "instructions",
                    JSONObject().apply {
                        put("task", "Select the spending category for this payment.")
                        put("note", "The observation names who was paid.")
                    },
                )
                put("criteria", criteria)
            },
        )
    }

    companion object {
        private const val TAG = "JevClient"
        const val DEFAULT_BASE_URL = "https://api.typesafe.ai"
        const val DEFAULT_MODEL = "jev-latest"
        private const val SYSTEM_ONE_PATH = "/v1/systemone"
        private const val Q_CATEGORY = "category"

        /** $0.042 per million input tokens; output is free. */
        const val USD_PER_INPUT_TOKEN = 0.042 / 1_000_000

        /**
         * Written as what each category *is*, because Jev reads criteria literally,
         * and kept non-overlapping: two options that could both fit one payment
         * split the probability between them and collapse confidence.
         */
        val CATEGORY_CRITERIA: List<Pair<Category, String>> = listOf(
            Category.FOOD to "Eating out, food delivery, restaurants, cafes, bakeries, coffee.",
            Category.GROCERIES to "Supermarkets, kirana shops, vegetables, milk, household provisions.",
            Category.TRANSPORT to "Cabs, autos, buses, trains, metro, fuel, tolls, parking, bike rental.",
            Category.SHOPPING to "Retail goods: clothing, electronics, furniture, online marketplaces.",
            Category.BILLS to "Recurring utilities: mobile, internet, electricity, gas, water, DTH.",
            Category.ENTERTAINMENT to "Streaming, music, cinema, games, app stores, events.",
            Category.HEALTH to "Doctors, hospitals, pharmacies, diagnostics, gyms, eye and dental care.",
            Category.TRAVEL to "Flights, hotels, holiday bookings, long-distance travel agents.",
            Category.RENT to "House rent, society maintenance, brokerage, accommodation.",
            Category.INVESTMENTS to "Mutual funds, stocks, deposits, insurance premiums, pension.",
            Category.EDUCATION to "School and college fees, tuition, courses, certifications.",
            Category.CASH to "Cash withdrawn from an ATM or deposited over a counter.",
            Category.FEES to "Bank charges, penalties, late fees, taxes levied by the bank.",
            Category.TRANSFER to "Money moved between accounts belonging to the same person.",
            Category.INCOME to "Money arriving: salary, refunds, interest, cashback, money received.",
            Category.OTHER to "A payment to an individual person, or anything the options above do not cover.",
        )
    }
}
