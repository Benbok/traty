package ru.my.traty.data.apartments

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import ru.my.traty.data.normalizeName
import java.math.BigDecimal
import java.math.RoundingMode

@Serializable
data class TenantServiceRule(
    val included: Boolean = true,
    val percent: Int = 100,
)

@Serializable
data class TenantShareConfig(
    val includeMeters: Boolean = true,
    val services: Map<String, TenantServiceRule> = emptyMap(),
) {
    fun ruleFor(title: String): TenantServiceRule {
        val rule = services[normalizeName(title)] ?: return TenantServiceRule()
        return TenantServiceRule(
            included = rule.included,
            percent = rule.percent.coerceIn(1, 100),
        )
    }

    fun withServiceRule(title: String, included: Boolean, percent: Int): TenantShareConfig {
        val key = normalizeName(title)
        if (key.isEmpty()) return this
        val clamped = percent.coerceIn(1, 100)
        val updated = services.toMutableMap()
        if (included && clamped == 100) {
            updated.remove(key)
        } else {
            updated[key] = TenantServiceRule(included = included, percent = clamped)
        }
        return copy(services = updated)
    }
}

data class TenantShareItem(
    val key: String,
    val title: String,
    val fullAmountKopecks: Long,
    val included: Boolean,
    val percent: Int,
    val tenantAmountKopecks: Long,
)

internal fun calculateTenantShareKopecks(fullAmountKopecks: Long, percent: Int): Long {
    val clamped = percent.coerceIn(0, 100)
    if (clamped == 100) return fullAmountKopecks
    if (clamped == 0 || fullAmountKopecks == 0L) return 0L
    return BigDecimal.valueOf(fullAmountKopecks)
        .multiply(BigDecimal.valueOf(clamped.toLong()))
        .divide(BigDecimal.valueOf(100L), 0, RoundingMode.HALF_UP)
        .longValueExact()
}

internal fun buildTenantShareItems(
    bills: List<UtilityBillDetails>,
    config: TenantShareConfig,
): List<TenantShareItem> = bills.flatMap { details ->
    val charges = details.charges
    if (charges.size > 1) {
        charges.mapIndexed { index, charge ->
            toTenantShareItem("${details.bill.id}:$index", charge.name, charge.amountKopecks, config)
        }
    } else {
        listOf(toTenantShareItem("${details.bill.id}:0", details.bill.title, details.totalKopecks, config))
    }
}

private fun toTenantShareItem(
    key: String,
    title: String,
    amountKopecks: Long,
    config: TenantShareConfig,
): TenantShareItem {
    val rule = config.ruleFor(title)
    return TenantShareItem(
        key = key,
        title = title,
        fullAmountKopecks = amountKopecks,
        included = rule.included,
        percent = rule.percent,
        tenantAmountKopecks = calculateTenantShareKopecks(amountKopecks, rule.percent),
    )
}

private val Context.tenantShareDataStore by preferencesDataStore(name = "tenant_share")

class TenantSharePreferences(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    fun observe(apartmentId: Long): Flow<TenantShareConfig> {
        val key = stringPreferencesKey("apartment_$apartmentId")
        return context.tenantShareDataStore.data.map { prefs ->
            val raw = prefs[key] ?: return@map TenantShareConfig()
            runCatching { json.decodeFromString<TenantShareConfig>(raw) }.getOrDefault(TenantShareConfig())
        }
    }

    suspend fun save(apartmentId: Long, config: TenantShareConfig) {
        val key = stringPreferencesKey("apartment_$apartmentId")
        context.tenantShareDataStore.edit { prefs ->
            prefs[key] = json.encodeToString(TenantShareConfig.serializer(), config)
        }
    }
}
