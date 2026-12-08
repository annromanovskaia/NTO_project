package ru.nto.guestmanagement.mobile.ui.form

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.nto.guestmanagement.mobile.R

class FormValidationTest {
    private val now = LocalDateTime.of(2026, 10, 14, 9, 0)
    private val valid = FormInput(
        fullName = "Сидоров Пётр Ильич",
        phone = "+79991234567",
        organization = "ООО НТО",
        purpose = "Встреча с сотрудником",
        date = "14.10.2026",
        timeFrom = "10:00",
        timeTo = "16:00",
    )

    private fun errors(input: FormInput) = validateForm(input, now).errors

    @Test
    fun validInputBuildsNormalizedBody() {
        val result = validateForm(
            valid.copy(fullName = "  Сидоров Пётр Ильич ", phone = " +79991234567 ", organization = "   "),
            now,
        )
        assertTrue(result.errors.isEmpty())
        assertNotNull(result.body)
        val body = result.body!!
        assertEquals("Сидоров Пётр Ильич", body.fullName)
        assertEquals("+79991234567", body.phone)
        assertNull(body.organization)
        assertEquals("2026-10-14T10:00:00", body.validFrom)
        assertEquals("2026-10-14T16:00:00", body.validTo)
    }

    @Test
    fun emptyInputReportsEveryRequiredField() {
        val result = validateForm(FormInput(), now)
        assertEquals(
            setOf(
                FormField.FULL_NAME, FormField.PHONE, FormField.PURPOSE,
                FormField.DATE, FormField.VALID_FROM, FormField.VALID_TO,
            ),
            result.errors.keys,
        )
        assertNull(result.body)
    }

    @Test
    fun lengthsAreCheckedAfterTrim() {
        assertTrue(FormField.FULL_NAME in errors(valid.copy(fullName = "  Иван  ")))
        assertTrue(FormField.FULL_NAME !in errors(valid.copy(fullName = "  Пётр И  ")))
        assertTrue(FormField.FULL_NAME in errors(valid.copy(fullName = "Я".repeat(151))))
        assertTrue(FormField.FULL_NAME !in errors(valid.copy(fullName = "Я".repeat(150))))
        assertTrue(FormField.PURPOSE in errors(valid.copy(purpose = " abcd ")))
        assertTrue(FormField.PURPOSE in errors(valid.copy(purpose = "a".repeat(201))))
        assertTrue(FormField.ORGANIZATION in errors(valid.copy(organization = "o".repeat(151))))
        assertTrue(FormField.ORGANIZATION !in errors(valid.copy(organization = "")))
    }

    @Test
    fun phoneFormat() {
        listOf("89991234567", "+7999123456", "+799912345678", "+7 9991234567", "+7(999)1234567", "+7999123456a")
            .forEach { assertTrue(it, FormField.PHONE in errors(valid.copy(phone = it))) }
        assertTrue(FormField.PHONE !in errors(valid.copy(phone = "  +79991234567  ")))
    }

    @Test
    fun nonExistingDatesAndTimesAreRejected() {
        listOf("31.02.2026", "29.02.2027", "14.10.26", "1.10.2026", "14-10-2026", "32.10.2026")
            .forEach { assertEquals(it, R.string.form_error_date, errors(valid.copy(date = it))[FormField.DATE]) }
        assertTrue(FormField.DATE !in errors(valid.copy(date = "29.02.2028", timeFrom = "10:00")))
        listOf("24:00", "9:00", "10:60", "1000", "10.00").forEach {
            assertEquals(it, R.string.form_error_time_from_format, errors(valid.copy(timeFrom = it))[FormField.VALID_FROM])
            assertEquals(it, R.string.form_error_time_to_format, errors(valid.copy(timeTo = it))[FormField.VALID_TO])
        }
    }

    @Test
    fun startNotBeforeNow() {
        assertEquals(
            R.string.form_error_time_from_past,
            errors(valid.copy(timeFrom = "08:59"))[FormField.VALID_FROM],
        )
        assertTrue(FormField.VALID_FROM !in errors(valid.copy(timeFrom = "09:00")))
        assertEquals(
            R.string.form_error_time_from_past,
            validateForm(valid.copy(timeFrom = "09:00"), now.plusSeconds(1)).errors[FormField.VALID_FROM],
        )
        assertEquals(
            R.string.form_error_time_from_past,
            errors(valid.copy(date = "13.10.2026"))[FormField.VALID_FROM],
        )
    }

    @Test
    fun endMustBeAfterStart() {
        assertEquals(R.string.form_error_time_to_order, errors(valid.copy(timeTo = "10:00"))[FormField.VALID_TO])
        assertEquals(R.string.form_error_time_to_order, errors(valid.copy(timeTo = "09:30"))[FormField.VALID_TO])
        assertTrue(FormField.VALID_TO !in errors(valid.copy(timeTo = "10:01")))
        assertTrue(FormField.VALID_TO !in errors(valid.copy(timeTo = "23:59")))
    }
}
