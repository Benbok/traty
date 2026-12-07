package ru.my.traty.ui.apartments

import android.app.Application
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import ru.my.traty.TratyApp
import ru.my.traty.data.apartments.ActiveUtilitySummary
import ru.my.traty.data.apartments.Apartment
import ru.my.traty.data.apartments.selectApartmentUtilitySummary

class ApartmentsViewModel(app: Application) : HousingViewModel(app) {
    private val billsRepo = (app as TratyApp).container.utilityBills

    internal val utilityByApartment = combine(
        billsRepo.observeAll(),
        billsRepo.observeAllTemplates(),
    ) { allBills, allTemplates ->
        val billsByApt = allBills.groupBy { it.bill.apartmentId }
        val templatesByApt = allTemplates.groupBy { it.apartmentId }
        val ids = billsByApt.keys + templatesByApt.keys
        ids.associateWith { id ->
            selectApartmentUtilitySummary(billsByApt[id].orEmpty(), templatesByApt[id].orEmpty())
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap<Long, ActiveUtilitySummary>())

    fun save(value: Apartment, onSaved: () -> Unit) = change(onSaved) { repo.saveApartment(value) }
}
