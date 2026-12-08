package ru.nto.guestmanagement.mobile.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.lifecycle.Lifecycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.nto.guestmanagement.mobile.testing.AppTestBase

class ListTest : AppTestBase() {
    private val allFilters = listOf(
        TestIds.REQUESTS_FILTER_ALL,
        TestIds.REQUESTS_FILTER_PENDING,
        TestIds.REQUESTS_FILTER_APPROVED,
        TestIds.REQUESTS_FILTER_REJECTED,
        TestIds.REQUESTS_FILTER_CANCELLED,
    )

    @Test
    fun cardsShowDataInApiOrderWithFormats() {
        server.add(CODE, "Второй Гость Тестович", "2026-10-15T09:30:00", "2026-10-15T11:00:00", status = "APPROVED")
        server.add(CODE, "Сидоров Пётр Ильич", "2026-10-14T10:00:00", "2026-10-14T16:00:00")
        server.add("Zz99", "Чужой Гость Иванович", "2026-10-14T10:00:00", "2026-10-14T16:00:00")
        server.employees["Zz99"] = "Другой"
        openList()

        assertEquals("Сидоров Пётр Ильич", textOf(card(0, TestIds.REQUEST_NAME)))
        assertEquals("14.10.2026", textOf(card(0, TestIds.REQUEST_DATE)))
        assertEquals("10:00–16:00", textOf(card(0, TestIds.REQUEST_TIME)))
        assertEquals("На рассмотрении", textOf(card(0, TestIds.REQUEST_STATUS)))
        assertEquals("Второй Гость Тестович", textOf(card(1, TestIds.REQUEST_NAME)))
        assertEquals("09:30–11:00", textOf(card(1, TestIds.REQUEST_TIME)))
        assertEquals("Одобрена", textOf(card(1, TestIds.REQUEST_STATUS)))
        assertFalse(exists(TestIds.requestsPos(2)))
    }

    @Test
    fun firstFourCardsVisibleWithoutScroll() {
        repeat(6) { server.add(CODE, "Гость Номер $it", "2026-10-14T1$it:00:00", "2026-10-14T1$it:30:00") }
        openList()
        (0..3).forEach { node(TestIds.requestsPos(it)).assertIsDisplayed() }
        allFilters.forEach { node(it).assertIsDisplayed() }
        node(TestIds.REQUESTS_ADD).assertIsDisplayed()
        node(TestIds.REQUESTS_REFRESH).assertIsDisplayed()
        node(TestIds.REQUESTS_LOGOUT).assertIsDisplayed()
    }

    @Test
    fun exactlyOneGetOnOpen() {
        openList()
        settle()
        assertEquals(1, listGets())
    }

    @Test
    fun filtersRequestWithStatusParameter() {
        server.add(CODE, "Сидоров Пётр Ильич", "2026-10-14T10:00:00", "2026-10-14T16:00:00")
        server.add(CODE, "Одобренный Гость", "2026-10-14T11:00:00", "2026-10-14T12:00:00", status = "APPROVED")
        openList()
        node(TestIds.REQUESTS_FILTER_ALL).assertIsSelected()
        node(TestIds.REQUESTS_FILTER_PENDING).assertIsNotSelected()

        val statuses = mapOf(
            TestIds.REQUESTS_FILTER_PENDING to "PENDING",
            TestIds.REQUESTS_FILTER_APPROVED to "APPROVED",
            TestIds.REQUESTS_FILTER_REJECTED to "REJECTED",
            TestIds.REQUESTS_FILTER_CANCELLED to "CANCELLED",
        )
        statuses.forEach { (tag, status) ->
            click(tag)
            waitUntil { listGets(status) == 1 }
            node(tag).assertIsSelected()
            node(TestIds.REQUESTS_FILTER_ALL).assertIsNotSelected()
        }

        click(TestIds.REQUESTS_FILTER_APPROVED)
        waitUntil { exists(TestIds.requestsPos(0)) }
        assertEquals("Одобренный Гость", textOf(card(0, TestIds.REQUEST_NAME)))
        assertFalse(exists(TestIds.requestsPos(1)))

        click(TestIds.REQUESTS_FILTER_ALL)
        waitUntil { listGets() == 2 }
        waitTag(TestIds.requestsPos(1))
    }

    @Test
    fun emptyResultShowsEmptyMessage() {
        openList()
        assertEquals("Заявок нет", textOf(TestIds.REQUESTS_EMPTY))
    }

    @Test
    fun initialErrorThenManualRetry() {
        server.failAll = true
        openList()
        waitTag(TestIds.REQUESTS_ERROR)
        node(TestIds.REQUESTS_REFRESH).assertIsDisplayed()
        assertFalse(exists(TestIds.REQUESTS_OFFLINE))

        server.failAll = false
        server.add(CODE, "Сидоров Пётр Ильич", "2026-10-14T10:00:00", "2026-10-14T16:00:00")
        click(TestIds.REQUESTS_REFRESH)
        waitTag(TestIds.requestsPos(0))
        assertFalse(exists(TestIds.REQUESTS_ERROR))
        assertFalse(exists(TestIds.REQUESTS_OFFLINE))
    }

    @Test
    fun refreshButtonVisibleDuringFirstLoad() {
        server.delayMs = 1_500
        kotlinx.coroutines.runBlocking { container.session.save(CODE) }
        launch()
        waitTag(TestIds.REQUESTS_REFRESH)
        node(TestIds.REQUESTS_REFRESH).assertIsDisplayed()
        click(TestIds.REQUESTS_REFRESH)
        waitListLoaded()
        settle()
        assertEquals(1, listGets())
    }

    @Test
    fun reloadFailureKeepsListAndRecovers() {
        server.add(CODE, "Сидоров Пётр Ильич", "2026-10-14T10:00:00", "2026-10-14T16:00:00")
        openList()

        server.failAll = true
        click(TestIds.REQUESTS_REFRESH)
        waitTag(TestIds.REQUESTS_OFFLINE)
        assertEquals("Нет связи", textOf(TestIds.REQUESTS_OFFLINE))
        assertTrue(exists(TestIds.requestsPos(0)))
        assertFalse(exists(TestIds.REQUESTS_ERROR))

        server.failAll = false
        click(TestIds.REQUESTS_REFRESH)
        waitNoTag(TestIds.REQUESTS_OFFLINE)
        assertTrue(exists(TestIds.requestsPos(0)))
    }

    @Test
    fun repeatedRefreshWhileLoadingMakesOneRequest() {
        openList()
        server.delayMs = 1_000
        repeat(3) { click(TestIds.REQUESTS_REFRESH) }
        waitUntil { listGets() >= 2 }
        settle(1_500)
        assertEquals(2, listGets())
    }

    @Test
    fun guardDecisionVisibleAfterManualRefresh() {
        val id = server.add(CODE, "Сидоров Пётр Ильич", "2026-10-14T10:00:00", "2026-10-14T16:00:00")
        openList()
        server.decide(id, "REJECTED", "Нет пропусков")
        click(TestIds.REQUESTS_REFRESH)
        waitUntil { runCatching { textOf(card(0, TestIds.REQUEST_STATUS)) == "Отклонена" }.getOrDefault(false) }
    }

    @Test
    fun returningFromBackgroundReloads() {
        openList()
        settle()
        assertEquals(1, listGets())
        scenario().moveToState(Lifecycle.State.CREATED)
        scenario().moveToState(Lifecycle.State.RESUMED)
        waitUntil { listGets() == 2 }
    }

    @Test
    fun navigatesToFormAndDetailsAndReloadsOnReturn() {
        server.add(CODE, "Сидоров Пётр Ильич", "2026-10-14T10:00:00", "2026-10-14T16:00:00")
        openList()
        click(TestIds.REQUESTS_ADD)
        waitTag(TestIds.FORM_SUBMIT)
        click(TestIds.FORM_BACK)
        waitTag(TestIds.REQUESTS_ADD)
        waitUntil { listGets() == 2 }

        click(TestIds.requestsPos(0))
        waitTag(TestIds.DETAILS_NAME)
        assertEquals("Сидоров Пётр Ильич", textOf(TestIds.DETAILS_NAME))
        click(TestIds.DETAILS_BACK)
        waitTag(TestIds.REQUESTS_ADD)
        waitUntil { listGets() == 3 }
    }
}
