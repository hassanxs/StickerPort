package pk.org.x.stickerport.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.chrono.HijrahDate

class OccasionCalendarTest {

    private fun gregorian(year: Int, month: Int, day: Int): LocalDate = LocalDate.from(HijrahDate.of(year, month, day))

    @Test
    fun `Ramadan is due the day before it starts`() {
        assertEquals(Reminder.RAMADAN, OccasionCalendar.dueOn(gregorian(1448, 9, 1).minusDays(1)))
    }

    @Test
    fun `Eid is due on the 29th fast`() {
        assertEquals(Reminder.EID, OccasionCalendar.dueOn(gregorian(1448, 9, 29)))
    }

    @Test
    fun `Eid ul Adha is due on the day of Arafah`() {
        assertEquals(Reminder.EID_ADHA, OccasionCalendar.dueOn(gregorian(1448, 12, 9)))
    }

    @Test
    fun `national days are due the day before`() {
        assertEquals(Reminder.AZADI, OccasionCalendar.dueOn(LocalDate.of(2027, 8, 13)))
        assertEquals(Reminder.PAKISTAN_DAY, OccasionCalendar.dueOn(LocalDate.of(2027, 3, 22)))
    }

    @Test
    fun `Fridays are Jumma, other days nothing`() {
        assertEquals(Reminder.JUMMA, OccasionCalendar.dueOn(LocalDate.of(2027, 1, 1))) // a Friday
        assertNull(OccasionCalendar.dueOn(LocalDate.of(2027, 1, 4))) // a Monday
    }

    @Test
    fun `a big day on a Friday wins over Jumma`() {
        val friday13August = LocalDate.of(2027, 8, 13)
        assertEquals(java.time.DayOfWeek.FRIDAY, friday13August.dayOfWeek)
        assertEquals(Reminder.AZADI, OccasionCalendar.dueOn(friday13August))
    }

    @Test
    fun `checks run at the next 9 or 21 o'clock`() {
        assertEquals(Duration.ofHours(2), ReminderScheduler.untilNextCheck(LocalDateTime.of(2027, 1, 1, 7, 0)))
        assertEquals(Duration.ofHours(1), ReminderScheduler.untilNextCheck(LocalDateTime.of(2027, 1, 1, 20, 0)))
        assertEquals(Duration.ofHours(11), ReminderScheduler.untilNextCheck(LocalDateTime.of(2027, 1, 1, 22, 0)))
    }
}
