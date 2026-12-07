package ru.my.traty.ui.apartments

import org.junit.Assert.assertEquals
import org.junit.Test
import ru.my.traty.R
import ru.my.traty.data.apartments.ResourceType

class HousingIllustrationsTest {
    @Test
    fun eachResourceTypeHasItsOwnIllustration() {
        val expected = mapOf(
            ResourceType.COLD_WATER to R.drawable.ic_housing_cold_water,
            ResourceType.HOT_WATER to R.drawable.ic_housing_hot_water,
            ResourceType.ELECTRICITY to R.drawable.ic_housing_electricity,
            ResourceType.GAS to R.drawable.ic_housing_gas,
        )

        assertEquals(expected, ResourceType.entries.associateWith { it.illustration })
        assertEquals(expected.size, expected.values.toSet().size)
    }

    @Test
    fun utilityServiceIllustrationMatchesCommonUtilityServicesAndFallsBackSafely() {
        assertEquals(R.drawable.ic_housing_electricity, utilityServiceIllustration("Электроснабжение"))
        assertEquals(R.drawable.ic_housing_electricity, utilityServiceIllustration("Мосэнергосбыт", "л/с 123"))
        assertEquals(R.drawable.ic_housing_hot_water, utilityServiceIllustration("Горячая вода"))
        assertEquals(R.drawable.ic_housing_hot_water, utilityServiceIllustration("Отопление"))
        assertEquals(R.drawable.ic_housing_cold_water, utilityServiceIllustration("Холодная вода", "УК Жилищник"))
        assertEquals(R.drawable.ic_housing_cold_water, utilityServiceIllustration("Водоотведение"))
        assertEquals(R.drawable.ic_housing_gas, utilityServiceIllustration("Газоснабжение"))
        assertEquals(R.drawable.ic_category_subscriptions, utilityServiceIllustration("Интернет", "Ростелеком"))
        assertEquals(R.drawable.ic_category_household, utilityServiceIllustration("Вывоз мусора ТКО"))
        assertEquals(R.drawable.ic_category_home, utilityServiceIllustration("Капремонт и содержание"))
        assertEquals(R.drawable.ic_category_home, utilityServiceIllustration("Капитальный ремонт"))
        assertEquals(R.drawable.ic_category_car, utilityServiceIllustration("Паркинг"))
        assertEquals(R.drawable.ic_housing_gas, utilityServiceIllustration("ЕПД", "Плита и газ"))
        assertEquals(R.drawable.ic_category_utilities, utilityServiceIllustration("Единая квитанция"))
    }
}
