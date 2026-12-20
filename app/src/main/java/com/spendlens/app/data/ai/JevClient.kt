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
 * Classifies a transaction with TypeSafe AI's Jev model.
 *
 * Jev is not a text generator: it answers a typed `Choice` over the category list
 * and returns a calibrated confidence, which is what makes a "don't guess" gate
 * possible. We ask one message per call on purpose - batching several messages
 * into one request measured *worse* (a grocery shop fell from 0.67 to 0.37 and
 * flipped to the wrong category) because each message needs its own state, so
 * batching duplicates the criteria while diluting attention. At ~$0.000035 a
 * call, accuracy is the cheaper trade.
 *
 * Raw HTTP rather than an SDK: TypeSafe ships a Python SDK only, and one endpoint
 * does not justify pulling a networking library into the app.
 */
class JevClient(
    private val apiKey: String,
    private val model: String = DEFAULT_MODEL,
    private val baseUrl: String = DEFAULT_BASE_URL,
) {

    data class Verdict(
        val category: Category,
        val confidence: Double,
        /** Probability the counterparty is an individual rather than a business. */
        val isPerson: Double,
        val inputTokens: Int,
    )

    sealed interface Result {
        data class Ok(val verdict: Verdict) : Result
        /** Retrying will not help: bad key, bad request. */
        data class Fatal(val message: String) : Result
        /** Transient: offline, rate-limited, server error. */
        data class Retryable(val message: String) : Result
    }

    suspend fun classify(smsBody: String): Result = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("state", smsBody)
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
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val status = connection.responseCode
            if (status !in 200..299) {
                val error = connection.errorStream?.bufferedReader()?.use(BufferedReader::readText).orEmpty()
                    .take(200)
                return@withContext when (status) {
                    401, 403 -> Result.Fatal("API key rejected ($status)")
                    400, 422 -> Result.Fatal("Request rejected ($status): $error")
                    429, in 500..599 -> Result.Retryable("Service busy ($status)")
                    else -> Result.Retryable("HTTP $status")
                }
            }

            val text = connection.inputStream.bufferedReader().use(BufferedReader::readText)
            parse(text)?.let { Result.Ok(it) } ?: Result.Fatal("Unexpected response shape")
        } catch (e: Exception) {
            Log.w(TAG, "Jev call failed", e)
            Result.Retryable(e.message ?: "network error")
        } finally {
            connection?.disconnect()
        }
    }

    private fun parse(json: String): Verdict? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val answers = root.optJSONObject("answers") ?: return null

        val choice = answers.optJSONObject(Q_CATEGORY) ?: return null
        val name = choice.optString("choice").takeIf { it.isNotBlank() } ?: return null
        val confidence = choice.optDouble("confidence", 0.0)

        // Unknown label from a future model revision must not silently become
        // OTHER with a high confidence - treat it as no answer at all.
        val category = Category.entries.firstOrNull { it.name == name } ?: return null

        val isPerson = answers.optJSONObject(Q_PERSON)?.optDouble("noul", 0.0) ?: 0.0
        val tokens = root.optJSONObject("usage")?.optInt("input_tokens", 0) ?: 0

        return Verdict(category, confidence, isPerson, tokens)
    }

    private fun buildQuestions(): JSONObject {
        val criteria = JSONObject()
        CATEGORY_CRITERIA.forEach { (category, description) ->
            criteria.put(category.name, description)
        }

        val categoryQuestion = JSONObject().apply {
            put("type", "choice")
            put(
                "instructions",
                JSONObject().apply {
                    put("task", "Select the spending category that this bank message describes.")
                    put("note", "The message is a transaction alert from an Indian bank.")
                },
            )
            put("criteria", criteria)
        }

        // Asked separately because Jev answers every question in one parallel pass
        // against the same state - a question cannot reference another's answer.
        val personQuestion = JSONObject().apply {
            put("type", "noul")
            put(
                "instructions",
                "The counterparty in this message is an individual person rather " +
                    "than a business or merchant.",
            )
        }

        return JSONObject().apply {
            put(Q_CATEGORY, categoryQuestion)
            put(Q_PERSON, personQuestion)
        }
    }

    companion object {
        private const val TAG = "JevClient"
        const val DEFAULT_BASE_URL = "https://api.typesafe.ai"
        const val DEFAULT_MODEL = "jev-latest"
        private const val SYSTEM_ONE_PATH = "/v1/systemone"
        private const val Q_CATEGORY = "category"
        private const val Q_PERSON = "counterparty_is_person"

        /** $0.042 per million input tokens; output is free. */
        const val USD_PER_INPUT_TOKEN = 0.042 / 1_000_000

        /**
         * Category descriptions, written as what the category *is* rather than as a
         * label, because Jev reads criteria literally. Two options that could both
         * satisfy the same transaction split the probability between them, so these
         * are deliberately non-overlapping.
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
