package ru.my.traty.data.apartments

import androidx.room.withTransaction
import ru.my.traty.data.AppDatabase
import java.time.LocalDate

class UtilityTrendRepository(private val db: AppDatabase) {
    private val dao get() = db.utilityTrend()

    fun observeLinks(apartmentId: Long) = dao.observeLinks(apartmentId)

    fun observeInputs(apartmentId: Long) = dao.observeInputs(apartmentId)

    internal suspend fun setRegisters(apartmentId: Long, target: UtilityTrendTarget, registerIds: Set<Long>) = db.withTransaction {
        val apartments = db.apartments()
        val meters = apartments.meters().filter { it.apartmentId == apartmentId }.associateBy { it.id }
        val registers = apartments.registers().filter { it.id in registerIds && it.meterId in meters }
        require(registers.size == registerIds.size) { "Выберите счётчики этой квартиры" }
        require(registers.isEmpty() || trendResource(registers.map { meters.getValue(it.meterId) }) != null) {
            "Выберите счётчики одного ресурса"
        }
        dao.deleteLinks(apartmentId, target.billKey, target.chargeKey)
        if (registers.isNotEmpty()) {
            dao.insertLinks(registers.map { UtilityTrendMeterLink(apartmentId, target.billKey, target.chargeKey, it.id) })
        }
    }

    suspend fun saveMonth(input: UtilityTrendMonthInput) = db.withTransaction {
        validateTrendMonth(input)
        if (input.from == null && input.billedVolumeMilli == null) {
            dao.deleteInput(input.apartmentId, input.billKey, input.chargeKey, input.month)
        } else {
            dao.upsertInputs(listOf(input))
        }
    }
}

internal fun validateTrendMonth(input: UtilityTrendMonthInput) {
    require(validUtilityMonth(input.month) && input.billKey.isNotBlank() && input.chargeKey.isNotBlank())
    val from = input.from
    val to = input.to
    require(from == null && to == null || from != null && to != null && from < to &&
        ReadingDates.normalized(from) && ReadingDates.normalized(to) && ReadingDates.decode(to) <= LocalDate.now()) {
        "Укажите две даты замеров, от более ранней к более поздней"
    }
    val volume = input.billedVolumeMilli
    require(volume == null && input.billedResource == null || volume != null && volume >= 0 &&
        input.billedResource in setOf(ResourceType.COLD_WATER.name, ResourceType.GAS.name, ResourceType.ELECTRICITY.name)) {
        "Укажите объём из квитанции"
    }
}
