package ru.nto.guestmanagement.mobile.ui

import androidx.compose.ui.test.assertIsDisplayed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.nto.guestmanagement.mobile.testing.AppTestBase

class DetailsTest : AppTestBase() {
    private fun openDetails(): Long {
        val id = server.add(
            CODE, "Сидоров Пётр Ильич", "2026-10-14T10:00:00", "2026-10-14T16:00:00",
            organization = "ООО НТО",
        )
        openList()
        click(TestIds.requestsPos(0))
        waitTag(TestIds.DETAILS_NAME)
        return id
    }

    private fun waitStatus(text: String) = waitText(TestIds.DETAILS_STATUS, text)

    @Test
    fun showsAllFieldsWithFormats() {
        val id = openDetails()
        assertEquals(id.toString(), textOf(TestIds.DETAILS_ID))
        assertEquals("Сидоров Пётр Ильич", textOf(TestIds.DETAILS_NAME))
        assertEquals("+79991234567", textOf(TestIds.DETAILS_PHONE))
        assertEquals("ООО НТО", textOf(TestIds.DETAILS_ORGANIZATION))
        assertEquals("Встреча с сотрудником", textOf(TestIds.DETAILS_PURPOSE))
        assertEquals("14.10.2026 10:00", textOf(TestIds.DETAILS_VALID_FROM))
        assertEquals("14.10.2026 16:00", textOf(TestIds.DETAILS_VALID_TO))
        assertEquals("На рассмотрении", textOf(TestIds.DETAILS_STATUS))
        assertEquals("14.10.2026 09:00", textOf(TestIds.DETAILS_CREATED_AT))
        assertEquals("14.10.2026 09:00", textOf(TestIds.DETAILS_UPDATED_AT))
        assertFalse(exists(TestIds.DETAILS_COMMENT))
        node(TestIds.DETAILS_CANCEL).assertIsDisplayed()
    }

    @Test
    fun organizationHiddenWhenAbsentAndCommentShownForRejected() {
        val id = server.add(CODE, "Без Организации Гость", "2026-10-14T10:00:00", "2026-10-14T16:00:00")
        server.decide(id, "REJECTED", "Сотрудник отсутствует в указанный день")
        openList()
        click(TestIds.requestsPos(0))
        waitTag(TestIds.DETAILS_NAME)
        assertFalse(exists(TestIds.DETAILS_ORGANIZATION))
        assertEquals("Сотрудник отсутствует в указанный день", textOf(TestIds.DETAILS_COMMENT))
        assertEquals("Отклонена", textOf(TestIds.DETAILS_STATUS))
        assertFalse(exists(TestIds.DETAILS_CANCEL))
    }

    @Test
    fun cancelWithConfirmation() {
        openDetails()
        click(TestIds.DETAILS_CANCEL)
        waitTag(TestIds.DETAILS_CANCEL_CONFIRM)
        click(TestIds.DETAILS_CANCEL_DISMISS)
        waitNoTag(TestIds.DETAILS_CANCEL_CONFIRM)
        assertEquals(0, server.log.count { it.endsWith("/cancel") })
        assertEquals("На рассмотрении", textOf(TestIds.DETAILS_STATUS))

        click(TestIds.DETAILS_CANCEL)
        waitTag(TestIds.DETAILS_CANCEL_CONFIRM)
        click(TestIds.DETAILS_CANCEL_CONFIRM)
        waitStatus("Отменена")
        waitNoTag(TestIds.DETAILS_CANCEL)

        click(TestIds.DETAILS_BACK)
        waitTag(TestIds.REQUESTS_ADD)
        waitUntil { runCatching { textOf(card(0, TestIds.REQUEST_STATUS)) == "Отменена" }.getOrDefault(false) }
    }

    @Test
    fun conflictShowsMessageAndRereadsDetails() {
        val id = openDetails()
        server.decide(id, "APPROVED")
        click(TestIds.DETAILS_CANCEL)
        waitTag(TestIds.DETAILS_CANCEL_CONFIRM)
        click(TestIds.DETAILS_CANCEL_CONFIRM)
        waitText(TestIds.DETAILS_CANCEL_ERROR, "Заявка уже рассмотрена")
        waitStatus("Одобрена")
        waitNoTag(TestIds.DETAILS_CANCEL)
        assertEquals("Заявка уже рассмотрена", textOf(TestIds.DETAILS_CANCEL_ERROR))

        click(TestIds.DETAILS_REFRESH)
        settle()
        assertTrue(exists(TestIds.DETAILS_CANCEL_ERROR))
    }

    @Test
    fun cancelNetworkErrorKeepsStatusAndAllowsRetry() {
        openDetails()
        server.failAll = true
        click(TestIds.DETAILS_CANCEL)
        waitTag(TestIds.DETAILS_CANCEL_CONFIRM)
        click(TestIds.DETAILS_CANCEL_CONFIRM)
        waitTag(TestIds.DETAILS_CANCEL_ERROR)
        assertEquals("На рассмотрении", textOf(TestIds.DETAILS_STATUS))

        server.failAll = false
        click(TestIds.DETAILS_CANCEL)
        waitTag(TestIds.DETAILS_CANCEL_CONFIRM)
        click(TestIds.DETAILS_CANCEL_CONFIRM)
        waitStatus("Отменена")
        waitNoTag(TestIds.DETAILS_CANCEL_ERROR)
    }

    @Test
    fun notFoundShowsErrorWithRetry() {
        val id = server.add(CODE, "Сидоров Пётр Ильич", "2026-10-14T10:00:00", "2026-10-14T16:00:00")
        openList()
        server.remove(id)
        click(TestIds.requestsPos(0))
        waitTag(TestIds.DETAILS_ERROR)
        node(TestIds.DETAILS_RETRY).assertIsDisplayed()
        node(TestIds.DETAILS_REFRESH).assertIsDisplayed()
        assertFalse(exists(TestIds.DETAILS_OFFLINE))
        click(TestIds.DETAILS_RETRY)
        waitUntil { server.count("GET /api/$CODE/requests/$id") == 2 }
    }

    @Test
    fun reloadFailureKeepsDetailsAndRecovers() {
        val id = openDetails()
        server.failAll = true
        click(TestIds.DETAILS_REFRESH)
        waitText(TestIds.DETAILS_OFFLINE, "Нет связи")
        assertEquals("Сидоров Пётр Ильич", textOf(TestIds.DETAILS_NAME))
        assertFalse(exists(TestIds.DETAILS_ERROR))

        server.failAll = false
        server.decide(id, "APPROVED")
        click(TestIds.DETAILS_REFRESH)
        waitNoTag(TestIds.DETAILS_OFFLINE)
        waitStatus("Одобрена")
    }

    @Test
    fun repeatedRefreshWhileLoadingMakesOneRequest() {
        val id = openDetails()
        settle()
        assertEquals(1, server.count("GET /api/$CODE/requests/$id"))
        server.delayMs = 1_000
        repeat(3) { click(TestIds.DETAILS_REFRESH) }
        settle(1_800)
        assertEquals(2, server.count("GET /api/$CODE/requests/$id"))
    }

    @Test
    fun systemBackReturnsToList() {
        openDetails()
        scenario().onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitTag(TestIds.REQUESTS_ADD)
    }

    @Test
    fun unauthorizedOnDetailsEndsSession() {
        openDetails()
        server.employees.remove(CODE)
        click(TestIds.DETAILS_REFRESH)
        waitTag(TestIds.AUTH_SESSION_EXPIRED)
    }
}
