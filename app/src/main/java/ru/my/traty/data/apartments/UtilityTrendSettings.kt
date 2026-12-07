package ru.my.traty.data.apartments

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Entity(
    tableName = "utility_trend_meter_links",
    primaryKeys = ["apartmentId", "billKey", "chargeKey", "registerId"],
    foreignKeys = [
        ForeignKey(entity = Apartment::class, parentColumns = ["id"], childColumns = ["apartmentId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = MeterRegister::class, parentColumns = ["id"], childColumns = ["registerId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("registerId")],
)
@Serializable
data class UtilityTrendMeterLink(val apartmentId: Long, val billKey: String, val chargeKey: String, val registerId: Long)

@Entity(
    tableName = "utility_trend_month_inputs",
    primaryKeys = ["apartmentId", "billKey", "chargeKey", "month"],
    foreignKeys = [
        ForeignKey(entity = Apartment::class, parentColumns = ["id"], childColumns = ["apartmentId"], onDelete = ForeignKey.CASCADE),
    ],
)
@Serializable
data class UtilityTrendMonthInput(
    val apartmentId: Long,
    val billKey: String,
    val chargeKey: String,
    val month: Int,
    val from: Long? = null,
    val to: Long? = null,
    val billedVolumeMilli: Long? = null,
    val billedResource: String? = null,
)

@Dao
interface UtilityTrendDao {
    @Query("SELECT * FROM utility_trend_meter_links WHERE apartmentId = :apartmentId")
    fun observeLinks(apartmentId: Long): Flow<List<UtilityTrendMeterLink>>

    @Query("SELECT * FROM utility_trend_month_inputs WHERE apartmentId = :apartmentId")
    fun observeInputs(apartmentId: Long): Flow<List<UtilityTrendMonthInput>>

    @Query("SELECT * FROM utility_trend_meter_links")
    suspend fun allLinks(): List<UtilityTrendMeterLink>

    @Query("SELECT * FROM utility_trend_month_inputs")
    suspend fun allInputs(): List<UtilityTrendMonthInput>

    @Insert
    suspend fun insertLinks(links: List<UtilityTrendMeterLink>)

    @Query("DELETE FROM utility_trend_meter_links WHERE apartmentId = :apartmentId AND billKey = :billKey AND chargeKey = :chargeKey")
    suspend fun deleteLinks(apartmentId: Long, billKey: String, chargeKey: String)

    @Upsert
    suspend fun upsertInputs(inputs: List<UtilityTrendMonthInput>)

    @Query("DELETE FROM utility_trend_month_inputs WHERE apartmentId = :apartmentId AND billKey = :billKey AND chargeKey = :chargeKey AND month = :month")
    suspend fun deleteInput(apartmentId: Long, billKey: String, chargeKey: String, month: Int)
}
