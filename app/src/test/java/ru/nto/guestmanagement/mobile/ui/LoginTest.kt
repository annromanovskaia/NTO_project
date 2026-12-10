package ru.nto.guestmanagement.mobile.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import ru.nto.guestmanagement.mobile.testing.AppTestBase

class LoginTest : AppTestBase() {
    @Test
    fun submitEnabledOnlyForValidCodeFormat() {
        launch()
        waitTag(TestIds.AUTH_CODE)
        node(TestIds.AUTH_SUBMIT).assertIsNotEnabled()
        listOf("abc", "abcde", "ab c", " abc", "ab-1", "абвг").forEach {
            type(TestIds.AUTH_CODE, it)
            node(TestIds.AUTH_SUBMIT).assertIsNotEnabled()
        }
        listOf("abcd", "AB12", "0000").forEach {
            type(TestIds.AUTH_CODE, it)
            node(TestIds.AUTH_SUBMIT).assertIsEnabled()
        }
    }

    @Test
    fun wrongCodeShowsErrorClearedOnEditAndRetryWorks() {
        launch()
        waitTag(TestIds.AUTH_CODE)
        type(TestIds.AUTH_CODE, "Zz99")
        click(TestIds.AUTH_SUBMIT)
        waitTag(TestIds.AUTH_ERROR)
        node(TestIds.AUTH_SUBMIT).assertIsEnabled()

        click(TestIds.AUTH_SUBMIT)
        waitUntil { server.count("GET /api/Zz99/auth") == 2 }
        waitTag(TestIds.AUTH_ERROR)

        type(TestIds.AUTH_CODE, "Zz9")
        waitNoTag(TestIds.AUTH_ERROR)

        type(TestIds.AUTH_CODE, CODE)
        click(TestIds.AUTH_SUBMIT)
        waitTag(TestIds.REQUESTS_ADD)
        assertEquals(CODE, savedCode())
    }

    @Test
    fun loadingBlocksRepeatedSubmit() {
        launch()
        waitTag(TestIds.AUTH_CODE)
        server.delayMs = 1_500
        type(TestIds.AUTH_CODE, CODE)
        click(TestIds.AUTH_SUBMIT)
        waitTag(TestIds.AUTH_LOADING)
        node(TestIds.AUTH_SUBMIT).assertIsNotEnabled()
        click(TestIds.AUTH_SUBMIT)
        waitTag(TestIds.REQUESTS_ADD)
        assertEquals(1, server.count("GET /api/$CODE/auth"))
    }

    @Test
    fun savedCodeSkipsLoginWithoutAuthRequest() {
        openList()
        relaunch()
        waitTag(TestIds.REQUESTS_ADD)
        waitListLoaded()
        assertEquals(0, server.count("GET /api/$CODE/auth"))
    }

    @Test
    fun logoutClearsCodeAndShowsEmptyField() {
        launch()
        waitTag(TestIds.AUTH_CODE)
        type(TestIds.AUTH_CODE, CODE)
        click(TestIds.AUTH_SUBMIT)
        waitTag(TestIds.REQUESTS_LOGOUT)
        click(TestIds.REQUESTS_LOGOUT)
        waitTag(TestIds.AUTH_CODE)
        assertEquals("", textOf(TestIds.AUTH_CODE))
        assertNull(savedCode())
        assertFalse(exists(TestIds.AUTH_SESSION_EXPIRED))

        relaunch()
        waitTag(TestIds.AUTH_CODE)
        settle()
        assertFalse(exists(TestIds.REQUESTS_ADD))
    }

    @Test
    fun unauthorizedAfterLoginEndsSession() {
        openList()
        server.employees.remove(CODE)
        click(TestIds.REQUESTS_REFRESH)
        waitTag(TestIds.AUTH_SESSION_EXPIRED)
        assertEquals("Сессия завершена", textOf(TestIds.AUTH_SESSION_EXPIRED))
        assertNull(savedCode())
    }
}
