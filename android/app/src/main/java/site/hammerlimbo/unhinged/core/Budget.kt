package site.hammerlimbo.unhinged.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.time.LocalDate

// Keeps the app inside the Gemini API free tier the whole project shares: 500 requests a day and 15 a minute for
// gemini-3.5-flash-lite (read from Google AI Studio, 21 Nov 2026). A line already read is never sent again, and
// each phone gets a daily share of cloud calls. Answers from the on-device model are free and not counted.
// Kept in step with web/src/lib/budget.ts.

/** A phone's daily share of cloud calls unless Remote Config says otherwise. */
const val CLOUD_CALLS_PER_DAY = 40
const val CACHE_SIZE = 300
private const val BUDGET_KEY = "cloudBudget.v1"
private const val CACHE_KEY = "readCache.v1"

@Serializable private data class Spent(val day: String, val used: Int)
@Serializable data class CachedReading(val key: String, val json: JsonElement, val onDevice: Boolean)

private val json = Json { ignoreUnknownKeys = true }

class CloudBudget(private val store: TextStore) {
    private fun spent(): Spent? = runCatching { store.read(BUDGET_KEY)?.let { json.decodeFromString(Spent.serializer(), it) } }.getOrNull()

    fun callsLeft(today: LocalDate = LocalDate.now(), perDay: Int = CLOUD_CALLS_PER_DAY): Int {
        val s = spent() ?: return perDay
        return if (s.day == today.toString()) maxOf(0, perDay - s.used) else perDay
    }

    fun spend(today: LocalDate = LocalDate.now()) {
        val s = spent()
        val used = if (s?.day == today.toString()) s.used + 1 else 1
        runCatching { store.write(BUDGET_KEY, json.encodeToString(Spent.serializer(), Spent(today.toString(), used))) }
    }

    private fun cache(): List<CachedReading> =
        runCatching { store.read(CACHE_KEY)?.let { json.decodeFromString(ListSerializer(CachedReading.serializer()), it) } }.getOrNull().orEmpty()

    fun cached(text: String): CachedReading? = cacheKey(text).let { k -> cache().firstOrNull { it.key == k } }

    fun remember(text: String, reading: JsonElement, onDevice: Boolean) {
        val k = cacheKey(text)
        val next = (listOf(CachedReading(k, reading, onDevice)) + cache().filter { it.key != k }).take(CACHE_SIZE)
        runCatching { store.write(CACHE_KEY, json.encodeToString(ListSerializer(CachedReading.serializer()), next)) }
    }
}

/** The same line, however it was spaced or capitalised, is one reading. */
fun cacheKey(text: String) = text.trim().lowercase().replace(Regex("\\s+"), " ")

/** Thrown when this phone's share is spent; it reads as a quota problem everywhere else. */
class DailyShareUsed : Exception("This phone's daily share of the free cloud allowance (quota) is used up")
