package ru.nto.guestmanagement.mobile.testing

import android.app.Application
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ActivityScenario
import io.ktor.client.engine.cio.CIO
import java.io.File
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import ru.nto.guestmanagement.mobile.Constants
import ru.nto.guestmanagement.mobile.MainActivity
import ru.nto.guestmanagement.mobile.data.TimeProvider
import ru.nto.guestmanagement.mobile.di.AppContainer
import ru.nto.guestmanagement.mobile.di.ContainerProvider
import ru.nto.guestmanagement.mobile.ui.TestIds

class TestApp : Application(), ContainerProvider {
    override val container: AppContainer get() = holder ?: error("Test container is not set")

    companion object {
        @Volatile var holder: AppContainer? = null
    }
}

class FakeTime(@Volatile var current: LocalDateTime) : TimeProvider {
    override fun now(): LocalDateTime = current
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-port", application = TestApp::class)
abstract class AppTestBase {
    @get:Rule val compose = createEmptyComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    protected lateinit var server: FakeServer
    protected lateinit var container: AppContainer
    protected val time = FakeTime(LocalDateTime.of(2026, 10, 14, 9, 0))
    private lateinit var storeScope: CoroutineScope
    private var scenario: ActivityScenario<MainActivity>? = null
    private var warmedUp = false

    @Before
    fun setUpBase() {
        server = FakeServer().also {
            it.clock = { time.now() }
            it.employees[CODE] = "Иванов Иван Иванович"
        }
        Constants.HOST = server.url
        storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file = File(tmp.root, "session.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(scope = storeScope) { file }
        container = AppContainer(CIO.create(), dataStore, time)
        TestApp.holder = container
    }

    @After
    fun tearDownBase() {
        scenario?.close()
        server.close()
        container.httpClient.close()
        storeScope.cancel()
        TestApp.holder = null
    }

    protected fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }

    protected fun relaunch() {
        scenario?.close()
        launch()
    }

    protected fun scenario(): ActivityScenario<MainActivity> = scenario!!

    protected fun openList() {
        runBlocking { container.session.save(CODE) }
        launch()
        waitListLoaded()
    }

    protected fun waitListLoaded() = waitUntil("list loaded") {
        exists(TestIds.REQUESTS_EMPTY) || exists(TestIds.requestsPos(0)) || exists(TestIds.REQUESTS_ERROR)
    }

    protected fun savedCode(): String? = runBlocking { container.session.current() }

    protected fun node(tag: String): SemanticsNodeInteraction = compose.onNodeWithTag(tag)

    protected fun click(tag: String) {
        node(tag).performClick()
    }

    protected fun type(tag: String, text: String) {
        node(tag).performTextReplacement(text)
    }

    protected fun exists(tag: String): Boolean =
        compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    protected fun waitTag(tag: String) = waitUntil("tag $tag exists") { exists(tag) }

    protected fun waitNoTag(tag: String) = waitUntil("tag $tag gone") { !exists(tag) }

    protected fun waitUntil(what: String = "condition", condition: () -> Boolean) {
        try {
            compose.waitUntil(if (warmedUp) TIMEOUT else COLD_START_TIMEOUT) {
                shadowOf(Looper.getMainLooper()).idle()
                condition()
            }
            warmedUp = true
        } catch (e: Throwable) {
            throw AssertionError("Timed out waiting for $what. Server log: ${server.log}", e)
        }
    }

    protected fun textOf(tag: String): String = textOf(node(tag))

    protected fun textOf(node: SemanticsNodeInteraction): String {
        val config = node.fetchSemanticsNode().config
        config.getOrNull(SemanticsProperties.EditableText)?.let { return it.text }
        return config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }.orEmpty()
    }

    protected fun waitText(tag: String, expected: String) = waitUntil("text '$expected' in $tag") {
        runCatching { textOf(tag) == expected }.getOrDefault(false)
    }

    protected fun card(index: Int, tag: String): SemanticsNodeInteraction =
        compose.onNode(hasTestTag(tag) and hasAnyAncestor(hasTestTag(TestIds.requestsPos(index))))

    protected fun settle(ms: Long = 400) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
        compose.waitForIdle()
    }

    protected fun listGets(status: String? = null): Int =
        server.count("GET /api/$CODE/requests" + (status?.let { "?status=$it" } ?: ""))

    companion object {
        const val CODE = "Ab12"
        const val TIMEOUT = 10_000L
        const val COLD_START_TIMEOUT = 60_000L
    }
}
