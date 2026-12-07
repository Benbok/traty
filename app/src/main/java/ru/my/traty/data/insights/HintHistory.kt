package ru.my.traty.data.insights

import android.content.Context

/**
 * Уникальный ключ показанной подсказки или уведомления: правило, объект и период.
 * По нему повторы отсеиваются и после сохранения траты, и в «Итоге дня».
 */
data class HintKey(
    val rule: String,
    val objectId: String,
    val periodId: String,
) {
    fun encode(): String = "$rule|$objectId|$periodId"

    companion object {
        fun parse(raw: String): HintKey? {
            val parts = raw.split('|')
            if (parts.size != 3) return null
            if (parts.any { it.isEmpty() }) return null
            return HintKey(parts[0], parts[1], parts[2])
        }
    }
}

/** Чистая логика дедупликации подсказок по правилу, объекту и периоду. */
object HintDeduplication {
    const val DEFAULT_MAX_ENTRIES = 250

    fun <T> filterUnseen(
        candidates: List<T>,
        seen: Set<String>,
        keyOf: (T) -> HintKey,
    ): List<T> {
        if (candidates.isEmpty()) return emptyList()
        val acceptedKeys = HashSet<String>(seen)
        val out = ArrayList<T>(candidates.size)
        for (item in candidates) {
            val encoded = keyOf(item).encode()
            if (acceptedKeys.add(encoded)) out += item
        }
        return out
    }

    fun appendSeen(
        existing: Set<String>,
        keys: Iterable<HintKey>,
        maxEntries: Int = DEFAULT_MAX_ENTRIES,
    ): Set<String> {
        val merged = LinkedHashSet<String>(existing)
        keys.forEach { merged += it.encode() }
        if (merged.size <= maxEntries) return merged
        return merged.toList().takeLast(maxEntries).toCollection(LinkedHashSet())
    }
}

/** Хранилище уже показанных подсказок. */
interface HintStore {
    fun seen(): Set<String>
    fun mark(keys: Iterable<HintKey>)
    fun clear()
}

/** Хранилище в памяти — для чистых расчётов и модульных тестов. */
class InMemoryHintStore(initial: Set<String> = emptySet()) : HintStore {
    private var keys: Set<String> = initial.toSet()

    override fun seen(): Set<String> = keys

    override fun mark(keys: Iterable<HintKey>) {
        this.keys = HintDeduplication.appendSeen(this.keys, keys)
    }

    override fun clear() {
        keys = emptySet()
    }
}

/** Сохраняет показанные подсказки в `SharedPreferences`, чтобы не повторяться между запусками. */
class PrefsHintStore(context: Context) : HintStore {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun seen(): Set<String> = synchronized(prefs) {
        prefs.getStringSet(KEY_SEEN, emptySet()).orEmpty().toSet()
    }

    override fun mark(keys: Iterable<HintKey>) {
        val list = keys.toList()
        if (list.isEmpty()) return
        synchronized(prefs) {
            val next = HintDeduplication.appendSeen(prefs.getStringSet(KEY_SEEN, emptySet()).orEmpty(), list)
            prefs.edit().putStringSet(KEY_SEEN, next).apply()
        }
    }

    override fun clear() {
        synchronized(prefs) {
            prefs.edit().remove(KEY_SEEN).apply()
        }
    }

    private companion object {
        const val PREFS_NAME = "assistant_hints"
        const val KEY_SEEN = "seen"
    }
}
