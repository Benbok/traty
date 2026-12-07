package ru.my.traty.ui.apartments

import androidx.annotation.DrawableRes
import ru.my.traty.R
import ru.my.traty.data.apartments.ResourceType
import java.util.Locale

@get:DrawableRes
internal val ResourceType.illustration: Int
    get() = when (this) {
        ResourceType.COLD_WATER -> R.drawable.ic_housing_cold_water
        ResourceType.HOT_WATER -> R.drawable.ic_housing_hot_water
        ResourceType.ELECTRICITY -> R.drawable.ic_housing_electricity
        ResourceType.GAS -> R.drawable.ic_housing_gas
    }

private val ruLocale = Locale.forLanguageTag("ru")
private val electricityRe = Regex("""электр|свет|мосэнерго|энергосбыт|ленэнерго|тнс\s*энерго|(?<![\p{L}])ээ(?![\p{L}])""")
private val hotWaterRe = Regex("""(?<![\p{L}])гвс(?![\p{L}])|горяч[\p{L}]*\s+вод|горячее\s+водоснаб|подогрев\s+вод|отоплен|теплоснаб|теплоэнерг|теплосет|моэк|(?<![\p{L}])тэц(?![\p{L}])|котельн""")
private val coldWaterRe = Regex("""(?<![\p{L}])хвс(?![\p{L}])|холодн[\p{L}]*\s+вод|водоотвед|водоканал|канализац|водоснаб|(?<![\p{L}])вод[аыеуой]?(?![\p{L}])|сток[\p{L}]*""")
private val gasRe = Regex("""(?<![\p{L}])(газ[\p{L}]*|мосгаз|мособлгаз|межрегионгаз|горгаз|облгаз|газоснаб[\p{L}]*)""")
private val internetRe = Regex("""интернет|wi-?fi|вайфай|телев|(?<![\p{L}])тв(?![\p{L}])|ростелеком|мгтс|дом\.?ру|билайн|связ|телефон""")
private val householdRe = Regex("""мусор|(?<![\p{L}])т[кб]о(?![\p{L}])|отход|уборк|клининг|хартия|эколайн""")
private val parkingRe = Regex("""паркинг|парков|машиномест|гараж|стоянк|шлагбаум""")
private val homeRe = Regex("""содержан|капитальн\p{L}*\s+ремонт|кап\.?\s*ремонт|капремонт|квартплат|жил[ьеёя]|домофон|лифт|консьерж|охран|(?<![\p{L}])(ук|тсж|жэк|жск)(?![\p{L}])|аренд|на[её]м|ипотек|антенн|радиоточк""")
private val taxRe = Regex("""налог|пени|пошлин|комисс""")

@DrawableRes
internal fun utilityServiceIllustration(title: String, note: String? = null): Int {
    matchUtilityIllustration(title)?.let { return it }
    if (!note.isNullOrBlank()) {
        matchUtilityIllustration(note)?.let { return it }
    }
    return R.drawable.ic_category_utilities
}

@DrawableRes
private fun matchUtilityIllustration(raw: String): Int? {
    val text = raw.trim().lowercase(ruLocale)
    if (text.isEmpty()) return null
    return when {
        hotWaterRe.containsMatchIn(text) -> R.drawable.ic_housing_hot_water
        coldWaterRe.containsMatchIn(text) -> R.drawable.ic_housing_cold_water
        electricityRe.containsMatchIn(text) -> R.drawable.ic_housing_electricity
        gasRe.containsMatchIn(text) -> R.drawable.ic_housing_gas
        internetRe.containsMatchIn(text) -> R.drawable.ic_category_subscriptions
        householdRe.containsMatchIn(text) -> R.drawable.ic_category_household
        parkingRe.containsMatchIn(text) -> R.drawable.ic_category_car
        homeRe.containsMatchIn(text) -> R.drawable.ic_category_home
        taxRe.containsMatchIn(text) -> R.drawable.ic_category_tax
        else -> null
    }
}
