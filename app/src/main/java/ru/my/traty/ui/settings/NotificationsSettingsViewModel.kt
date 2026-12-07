package ru.my.traty.ui.settings

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.my.traty.TratyApp
import ru.my.traty.data.AppSettings
import java.time.LocalTime

class NotificationsSettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = (application as TratyApp).container.settings

    val settings: StateFlow<AppSettings> = repo.flow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    var errorMessage by mutableStateOf<String?>(null)
        private set

    fun setUtilityMetersEnabled(enabled: Boolean) = save { repo.setUtilityMetersNotifyEnabled(enabled) }

    fun setUtilityMetersDeadlineDay(day: Int) = save { repo.setUtilityMetersDeadlineDay(day) }

    fun setUtilityMetersDaysBefore(days: Int) = save { repo.setUtilityMetersDaysBefore(days) }

    fun setUtilityPaymentEnabled(enabled: Boolean) = save { repo.setUtilityPaymentNotifyEnabled(enabled) }

    fun setUtilityPaymentDeadlineDay(day: Int) = save { repo.setUtilityPaymentDeadlineDay(day) }

    fun setUtilityPaymentDaysBefore(days: Int) = save { repo.setUtilityPaymentDaysBefore(days) }

    fun setDailyDigestEnabled(enabled: Boolean) = save { repo.setDailyDigestEnabled(enabled) }

    fun setDailyDigestTime(time: LocalTime) = save { repo.setDailyDigestTime(time) }

    fun setBudgetAlertsEnabled(enabled: Boolean) = save { repo.setBudgetAlertsEnabled(enabled) }

    fun setWeeklyTasksNotify(enabled: Boolean) = save { repo.setWeeklyTasksNotify(enabled) }

    private fun save(change: suspend () -> Unit) = viewModelScope.launch {
        errorMessage = null
        try {
            change()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            errorMessage = "Не удалось сохранить настройку уведомления"
        }
    }
}
