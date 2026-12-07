package ru.my.traty.ui.apartments

import android.app.Application
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import ru.my.traty.TratyApp
import ru.my.traty.data.apartments.Meter
import ru.my.traty.data.apartments.MeterRegister
import ru.my.traty.data.apartments.UtilityTrendMonthInput
import ru.my.traty.data.apartments.UtilityTrendPoint
import ru.my.traty.data.apartments.UtilityTrendTarget
import ru.my.traty.data.apartments.buildUtilityTrend

internal data class UtilityTrendViewData(
    val meters: List<Meter> = emptyList(),
    val registers: List<MeterRegister> = emptyList(),
    val linkedIds: Set<Long> = emptySet(),
    val points: List<UtilityTrendPoint> = emptyList(),
    val error: String? = null,
)

internal class UtilityTrendViewModel(app: Application) : HousingViewModel(app) {
    private val container = (app as TratyApp).container
    private val trend = container.utilityTrend

    fun observe(apartmentId: Long, target: UtilityTrendTarget) = combine(
        container.utilityBills.observe(apartmentId), snapshot,
        trend.observeLinks(apartmentId), trend.observeInputs(apartmentId),
    ) { bills, snapshot, links, inputs ->
        val meters = snapshot.meters.filter { it.apartmentId == apartmentId }
        val meterIds = meters.mapTo(hashSetOf()) { it.id }
        UtilityTrendViewData(
            meters = meters,
            registers = snapshot.registers.filter { it.meterId in meterIds },
            linkedIds = links.filter { it.billKey == target.billKey && it.chargeKey == target.chargeKey }
                .mapTo(hashSetOf()) { it.registerId },
            points = buildUtilityTrend(apartmentId, target, bills, snapshot, links, inputs),
        )
    }.flowOn(Dispatchers.Default).catch {
        emit(UtilityTrendViewData(error = "Не удалось загрузить историю начислений."))
    }

    fun setRegisters(apartmentId: Long, target: UtilityTrendTarget, registerIds: Set<Long>, onSaved: () -> Unit) =
        change(onSaved, "Не удалось сохранить счётчики.") { trend.setRegisters(apartmentId, target, registerIds) }

    fun saveMonth(input: UtilityTrendMonthInput, onSaved: () -> Unit) =
        change(onSaved, "Не удалось сохранить данные месяца.") { trend.saveMonth(input) }
}
