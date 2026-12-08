package ru.nto.guestmanagement.mobile.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.nto.guestmanagement.mobile.testing.AppTestBase

class FormTest : AppTestBase() {
    private val errorTags = listOf(
        TestIds.FORM_ERROR_FULL_NAME,
        TestIds.FORM_ERROR_PHONE,
        TestIds.FORM_ERROR_PURPOSE,
        TestIds.FORM_ERROR_DATE,
        TestIds.FORM_ERROR_VALID_FROM,
        TestIds.FORM_ERROR_VALID_TO,
    )

    private fun openForm() {
        openList()
        click(TestIds.REQUESTS_ADD)
        waitTag(TestIds.FORM_SUBMIT)
    }

    private fun fillValid(
        fullName: String = "Сидоров Пётр Ильич",
        phone: String = "+79991234567",
        organization: String = "ООО НТО",
        date: String = "14.10.2026",
        from: String = "10:00",
        to: String = "16:00",
    ) {
        type(TestIds.FORM_FULL_NAME, fullName)
        type(TestIds.FORM_PHONE, phone)
        type(TestIds.FORM_ORGANIZATION, organization)
        type(TestIds.FORM_PURPOSE, "Встреча с сотрудником")
        type(TestIds.FORM_DATE, date)
        type(TestIds.FORM_TIME_FROM, from)
        type(TestIds.FORM_TIME_TO, to)
    }

    private fun posts() = server.count("POST /api/$CODE/requests")

    @Test
    fun noErrorsOnOpenAllErrorsAfterSubmitAndNoRequest() {
        openForm()
        (errorTags + TestIds.FORM_ERROR_ORGANIZATION).forEach { assertFalse(it, exists(it)) }
        click(TestIds.FORM_SUBMIT)
        errorTags.forEach { waitTag(it) }
        assertFalse(exists(TestIds.FORM_ERROR_ORGANIZATION))
        settle()
        assertEquals(0, posts())
    }

    @Test
    fun errorsUpdateWhileEditingAfterFirstAttempt() {
        openForm()
        type(TestIds.FORM_FULL_NAME, "Ив")
        assertFalse(exists(TestIds.FORM_ERROR_FULL_NAME))
        click(TestIds.FORM_SUBMIT)
        waitTag(TestIds.FORM_ERROR_FULL_NAME)
        type(TestIds.FORM_FULL_NAME, "Иванов Иван")
        waitNoTag(TestIds.FORM_ERROR_FULL_NAME)
        type(TestIds.FORM_DATE, "31.02.2026")
        waitTag(TestIds.FORM_ERROR_DATE)
        type(TestIds.FORM_DATE, "28.02.2027")
        waitNoTag(TestIds.FORM_ERROR_DATE)
    }

    @Test
    fun invalidDateAndTimeValuesRejected() {
        openForm()
        fillValid(date = "29.02.2027", from = "24:00", to = "9:00")
        click(TestIds.FORM_SUBMIT)
        waitTag(TestIds.FORM_ERROR_DATE)
        waitTag(TestIds.FORM_ERROR_VALID_FROM)
        waitTag(TestIds.FORM_ERROR_VALID_TO)
        type(TestIds.FORM_DATE, "14.10.26")
        type(TestIds.FORM_TIME_FROM, "10:00")
        type(TestIds.FORM_TIME_TO, "10:00")
        waitNoTag(TestIds.FORM_ERROR_VALID_FROM)
        assertTrue(exists(TestIds.FORM_ERROR_DATE))
        assertEquals("Окончание должно быть позже начала", textOf(TestIds.FORM_ERROR_VALID_TO))
        settle()
        assertEquals(0, posts())
    }

    @Test
    fun startBeforeNowRejectedExactNowAllowed() {
        openForm()
        fillValid(from = "08:59")
        click(TestIds.FORM_SUBMIT)
        waitText(TestIds.FORM_ERROR_VALID_FROM, "Начало не может быть раньше текущего времени")
        type(TestIds.FORM_TIME_FROM, "09:00")
        waitNoTag(TestIds.FORM_ERROR_VALID_FROM)
        click(TestIds.FORM_SUBMIT)
        waitTag(TestIds.REQUESTS_ADD)
        assertEquals(1, posts())
    }

    @Test
    fun validSubmitSendsNormalizedBodyAndReturnsToList() {
        server.add(
            CODE, "Старый Гость Тестович", "2026-10-14T11:00:00", "2026-10-14T12:00:00",
            status = "APPROVED", phone = "+79990000000",
        )
        openList()
        click(TestIds.REQUESTS_FILTER_APPROVED)
        waitUntil { listGets("APPROVED") == 1 }
        click(TestIds.REQUESTS_ADD)
        waitTag(TestIds.FORM_SUBMIT)

        fillValid(fullName = "  Сидоров Пётр Ильич  ", phone = " +79991234567 ", organization = "   ")
        click(TestIds.FORM_SUBMIT)
        waitTag(TestIds.REQUESTS_ADD)

        val body = JSONObject(server.lastCreateBody!!)
        assertEquals("Сидоров Пётр Ильич", body.getString("fullName"))
        assertEquals("+79991234567", body.getString("phone"))
        assertTrue(body.has("organization") && body.isNull("organization"))
        assertEquals("Встреча с сотрудником", body.getString("purpose"))
        assertEquals("2026-10-14T10:00:00", body.getString("validFrom"))
        assertEquals("2026-10-14T16:00:00", body.getString("validTo"))
        assertEquals(setOf("fullName", "phone", "organization", "purpose", "validFrom", "validTo"), body.keys().asSequence().toSet())

        node(TestIds.REQUESTS_FILTER_ALL).assertIsSelected()
        waitTag(TestIds.requestsPos(1))
        assertEquals("Сидоров Пётр Ильич", textOf(card(0, TestIds.REQUEST_NAME)))
    }

    @Test
    fun duplicateShowsCommonMessage() {
        server.add(CODE, "Сидоров Пётр Ильич", "2026-10-14T12:00:00", "2026-10-14T13:00:00")
        openForm()
        fillValid()
        click(TestIds.FORM_SUBMIT)
        waitText(TestIds.FORM_ERROR_COMMON, "На это время уже есть заявка для указанного телефона")
        node(TestIds.FORM_SUBMIT).assertIsDisplayed()
    }

    @Test
    fun serverFieldErrorsShownUnderFieldsAndClearedByThatFieldOnly() {
        openForm()
        fillValid()
        server.nextFieldErrors = mapOf(
            "validFrom" to "Время начала уже прошло",
            "validTo" to "Окончание в другой день",
            "phone" to "Телефон отклонён",
        )
        click(TestIds.FORM_SUBMIT)
        waitText(TestIds.FORM_ERROR_VALID_FROM, "Время начала уже прошло")
        assertEquals("Окончание в другой день", textOf(TestIds.FORM_ERROR_VALID_TO))
        assertEquals("Телефон отклонён", textOf(TestIds.FORM_ERROR_PHONE))

        type(TestIds.FORM_DATE, "15.10.2026")
        settle(100)
        assertTrue(exists(TestIds.FORM_ERROR_VALID_FROM))
        assertTrue(exists(TestIds.FORM_ERROR_VALID_TO))

        type(TestIds.FORM_TIME_FROM, "10:30")
        waitNoTag(TestIds.FORM_ERROR_VALID_FROM)
        assertTrue(exists(TestIds.FORM_ERROR_VALID_TO))
        assertTrue(exists(TestIds.FORM_ERROR_PHONE))

        click(TestIds.FORM_SUBMIT)
        waitTag(TestIds.REQUESTS_ADD)
        assertEquals(2, posts())
    }

    @Test
    fun networkErrorKeepsInputAndAllowsRetry() {
        openForm()
        fillValid()
        server.failAll = true
        click(TestIds.FORM_SUBMIT)
        waitTag(TestIds.FORM_ERROR_COMMON)
        assertEquals("Сидоров Пётр Ильич", textOf(TestIds.FORM_FULL_NAME))
        assertEquals("16:00", textOf(TestIds.FORM_TIME_TO))

        server.failAll = false
        click(TestIds.FORM_SUBMIT)
        waitTag(TestIds.REQUESTS_ADD)
    }

    @Test
    fun loadingIndicatorAndNoDoubleSubmit() {
        openForm()
        fillValid()
        server.delayMs = 1_500
        click(TestIds.FORM_SUBMIT)
        waitTag(TestIds.FORM_LOADING)
        node(TestIds.FORM_SUBMIT).assertIsDisplayed().assertIsNotEnabled()
        click(TestIds.FORM_SUBMIT)
        waitTag(TestIds.REQUESTS_ADD)
        assertEquals(1, posts())
    }

    @Test
    fun inputSurvivesRotation() {
        openForm()
        type(TestIds.FORM_FULL_NAME, "Сидоров Пётр Ильич")
        type(TestIds.FORM_TIME_FROM, "10:00")
        scenario().recreate()
        waitTag(TestIds.FORM_FULL_NAME)
        assertEquals("Сидоров Пётр Ильич", textOf(TestIds.FORM_FULL_NAME))
        assertEquals("10:00", textOf(TestIds.FORM_TIME_FROM))
    }

    @Test
    fun unauthorizedOnSubmitEndsSession() {
        openForm()
        fillValid()
        server.employees.remove(CODE)
        click(TestIds.FORM_SUBMIT)
        waitTag(TestIds.AUTH_SESSION_EXPIRED)
    }
}
