package ru.my.traty.data.apartments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.my.traty.data.Expense
import java.time.LocalDate

class UtilityRemindersTest {
    private val apt1 = Apartment(id = 1, name = "Студия")
    private val apt2 = Apartment(id = 2, name = "Двушка")
    private val archivedApt = Apartment(id = 3, name = "Старая", archived = true)

    private fun meter(id: Long, apartmentId: Long, archived: Boolean = false) = Meter(
        id = id,
        apartmentId = apartmentId,
        resource = ResourceType.COLD_WATER.name,
        name = "ХВС",
        archived = archived,
    )

    private fun snapshotWithMeters(
        submittedInMonth: Int? = null,
        includeSecondApartment: Boolean = false,
    ): ApartmentSnapshot {
        val meters = listOfNotNull(
            meter(10, apt1.id),
            meter(20, apt2.id).takeIf { includeSecondApartment },
            meter(30, archivedApt.id),
        )
        val registers = meters.map { MeterRegister(id = it.id * 10, meterId = it.id, code = "T1") }
        val readings = registers.map {
            MeterReading(id = it.id, registerId = it.id, valueMilli = 12_000, measuredAt = ReadingDates.encode(LocalDate.of(2026, 11, 20)))
        }
        val submissions = if (submittedInMonth != null) {
            listOf(ReadingSubmission(id = 1, meterId = 10, submittedAt = ReadingDates.encode(LocalDate.of(2026, 11, 22)), month = submittedInMonth))
        } else {
            emptyList()
        }
        val links = if (submittedInMonth != null) {
            listOf(SubmissionReading(submissionId = 1, readingId = 100))
        } else {
            emptyList()
        }
        return ApartmentSnapshot(
            apartments = listOfNotNull(apt1, apt2.takeIf { includeSecondApartment }, archivedApt),
            meters = meters,
            registers = registers,
            readings = readings,
            submissions = submissions,
            submissionReadings = links,
        )
    }

    @Test
    fun metersReminderFiresDailyFrom3DaysBeforeDeadlineUntilDeadlineWhenMissing() {
        val snapshot = snapshotWithMeters(submittedInMonth = null)
        val settings = UtilityReminderSettings()

        // До окна (21 число) — тишина
        assertTrue(buildUtilityReminders(snapshot, emptyList(), emptyList(), settings, LocalDate.of(2026, 11, 21)).isEmpty())

        // В окне: 22, 23, 24, 25
        val day22 = buildUtilityReminders(snapshot, emptyList(), emptyList(), settings, LocalDate.of(2026, 11, 22)).single()
        assertEquals(UtilityReminderKind.METERS, day22.kind)
        assertEquals(3L, day22.daysLeft)
        assertEquals("Передайте показания до 25 числа", day22.title)
        assertTrue(day22.body.contains("Студия"))

        val day24 = buildUtilityReminders(snapshot, emptyList(), emptyList(), settings, LocalDate.of(2026, 11, 24)).single()
        assertEquals("Завтра последний день передачи показаний", day24.title)

        val day25 = buildUtilityReminders(snapshot, emptyList(), emptyList(), settings, LocalDate.of(2026, 11, 25)).single()
        assertEquals("Сегодня последний день передачи показаний", day25.title)

        // После срока (26 число) — тишина
        assertTrue(buildUtilityReminders(snapshot, emptyList(), emptyList(), settings, LocalDate.of(2026, 11, 26)).isEmpty())
    }

    @Test
    fun metersReminderStopsWhenAllActiveMetersSubmittedOrAlreadySentToday() {
        val today = LocalDate.of(2026, 11, 23)
        val submittedSnapshot = snapshotWithMeters(submittedInMonth = 202611)
        assertTrue(buildUtilityReminders(submittedSnapshot, emptyList(), emptyList(), UtilityReminderSettings(), today).isEmpty())

        val missingSnapshot = snapshotWithMeters(submittedInMonth = null)
        assertTrue(
            buildUtilityReminders(
                missingSnapshot,
                emptyList(),
                emptyList(),
                UtilityReminderSettings(),
                today,
                lastMetersSentEpochDay = today.toEpochDay(),
            ).isEmpty(),
        )
    }

    @Test
    fun paymentReminderChecksPreviousMonthBillsAndTemplatesBetween7And10() {
        val snapshot = ApartmentSnapshot(apartments = listOf(apt1), meters = emptyList(), registers = emptyList(), readings = emptyList(), submissions = emptyList(), submissionReadings = emptyList())
        val unpaidBill = UtilityBillDetails(
            bill = UtilityBill(id = 1, apartmentId = apt1.id, month = 202611, title = "Отопление"),
            rows = listOf(UtilityChargeRow(billId = 1, position = 0, charge = UtilityCharge("Отопление", 500_000))),
            payment = null,
        )
        val settings = UtilityReminderSettings()

        // 6 декабря — ещё рано
        assertTrue(buildUtilityReminders(snapshot, listOf(unpaidBill), emptyList(), settings, LocalDate.of(2026, 12, 6)).isEmpty())

        // 7..10 декабря — напоминает про ноябрь
        val day7 = buildUtilityReminders(snapshot, listOf(unpaidBill), emptyList(), settings, LocalDate.of(2026, 12, 7)).single()
        assertEquals(UtilityReminderKind.PAYMENTS, day7.kind)
        assertEquals("Оплатите ЖКУ до 10 числа", day7.title)
        assertEquals("Студия, за ноябрь: к оплате 5 000 ₽", day7.body.replace('\u00A0', ' '))

        val day10 = buildUtilityReminders(snapshot, listOf(unpaidBill), emptyList(), settings, LocalDate.of(2026, 12, 10)).single()
        assertEquals("Сегодня последний день оплаты ЖКУ", day10.title)

        // После оплаты — тишина
        val paidBill = unpaidBill.copy(
            bill = unpaidBill.bill.copy(expenseId = 99),
            payment = Expense(id = 99, amountKopecks = 500_000, categoryId = 1, timestamp = 0L),
        )
        assertTrue(buildUtilityReminders(snapshot, listOf(paidBill), emptyList(), settings, LocalDate.of(2026, 12, 8)).isEmpty())
    }

    @Test
    fun paymentReminderTriggersForPendingTemplatesEvenWithoutEnteredAmounts() {
        val snapshot = ApartmentSnapshot(apartments = listOf(apt1, apt2), meters = emptyList(), registers = emptyList(), readings = emptyList(), submissions = emptyList(), submissionReadings = emptyList())
        val template = UtilityTemplate(id = 1, apartmentId = apt1.id, position = 0, name = "Электроснабжение", fromMonth = 202610)
        val reminder = buildUtilityReminders(snapshot, emptyList(), listOf(template), UtilityReminderSettings(), LocalDate.of(2026, 12, 8)).single()
        assertEquals(UtilityReminderKind.PAYMENTS, reminder.kind)
        assertEquals("Студия, за ноябрь: ждут ввода: 1", reminder.body)
    }

    @Test
    fun paymentReminderHandlesMonthBoundaryWhenDeadlineIsEarlyInNextMonth() {
        val snapshot = ApartmentSnapshot(apartments = listOf(apt1), meters = emptyList(), registers = emptyList(), readings = emptyList(), submissions = emptyList(), submissionReadings = emptyList())
        val unpaidBill = UtilityBillDetails(
            bill = UtilityBill(id = 1, apartmentId = apt1.id, month = 202611, title = "Вода"),
            rows = listOf(UtilityChargeRow(billId = 1, position = 0, charge = UtilityCharge("Вода", 100_000))),
            payment = null,
        )
        val settings = UtilityReminderSettings(
            meters = UtilityReminderConfig(enabled = false, deadlineDay = 25, daysBefore = 3),
            payments = UtilityReminderConfig(enabled = true, deadlineDay = 2, daysBefore = 3),
        )
        // 30 ноября: до 2 декабря ровно 2 дня
        val nov30 = buildUtilityReminders(snapshot, listOf(unpaidBill), emptyList(), settings, LocalDate.of(2026, 11, 30)).single()
        assertEquals(2L, nov30.daysLeft)
        assertEquals("Оплатите ЖКУ до 2 числа", nov30.title)
        assertEquals("Студия, за ноябрь: к оплате 1 000 ₽", nov30.body.replace('\u00A0', ' '))
    }

    @Test
    fun describeWindowFormatsExpectedRussianText() {
        assertEquals(
            "Каждый день с 22 по 25 число",
            describeUtilityReminderWindow(UtilityReminderConfig(enabled = true, deadlineDay = 25, daysBefore = 3)),
        )
        assertEquals(
            "Каждый день с 7 по 10 число",
            describeUtilityReminderWindow(UtilityReminderConfig(enabled = true, deadlineDay = 10, daysBefore = 3)),
        )
        assertEquals(
            "Напоминать 25 числа",
            describeUtilityReminderWindow(UtilityReminderConfig(enabled = true, deadlineDay = 25, daysBefore = 0)),
        )
        assertEquals(
            "Отключено",
            describeUtilityReminderWindow(UtilityReminderConfig(enabled = false, deadlineDay = 25, daysBefore = 3)),
        )
    }
}
