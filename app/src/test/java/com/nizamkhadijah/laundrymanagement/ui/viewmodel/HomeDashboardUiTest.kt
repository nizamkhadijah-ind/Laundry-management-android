package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserSession
import com.nizamkhadijah.laundrymanagement.domain.model.UserSessionStatus
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.ui.navigation.LaundryAppShell
import com.nizamkhadijah.laundrymanagement.ui.navigation.MainDestination
import com.nizamkhadijah.laundrymanagement.ui.screens.HomeScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class HomeDashboardUiTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        ShadowChoreographer.reset()
    }

    @Test
    fun `loading state shows loading indicators without fake zero amounts`() {
        val rendered = renderContent {
            HomeScreen(
                uiState = HomeUiState(),
                onNavigateToOrders = {},
                onNavigateToDestination = {}
            )
        }

        assertTrue(rendered.tags.contains("home_cash_in_loading"))
        assertTrue(rendered.tags.contains("home_orders_today_loading"))
        assertTrue(rendered.texts.contains("Uang Masuk Hari Ini"))
        assertTrue(rendered.texts.contains("Pesanan Hari Ini"))
        assertFalse(rendered.texts.contains("Omzet Hari Ini"))
        assertFalse(rendered.texts.contains("Rp 0"))
        assertFalse(rendered.texts.contains("0"))
    }

    @Test
    fun `success state renders real formatted Rupiah count and zero empty copy`() {
        val nonZero = renderContent {
            HomeScreen(
                uiState = HomeUiState(
                    cashInTodayState = HomeCashInMetricState.Success(150_000L),
                    ordersTodayState = HomeOrdersTodayMetricState.Success(7)
                ),
                onNavigateToOrders = {},
                onNavigateToDestination = {}
            )
        }
        assertTrue(nonZero.texts.contains("Uang Masuk Hari Ini"))
        assertTrue(nonZero.texts.contains("Rp 150.000"))
        assertTrue(nonZero.texts.contains("7"))
        assertTrue(nonZero.texts.contains(context.getString(R.string.home_metric_cash_in_supporting)))
        assertTrue(nonZero.texts.contains(context.getString(R.string.home_metric_orders_supporting)))

        val zero = renderContent {
            HomeScreen(
                uiState = HomeUiState(
                    cashInTodayState = HomeCashInMetricState.Success(0L),
                    ordersTodayState = HomeOrdersTodayMetricState.Success(0)
                ),
                onNavigateToOrders = {},
                onNavigateToDestination = {}
            )
        }
        assertTrue(zero.texts.contains("Rp 0"))
        assertTrue(zero.texts.contains("0"))
        assertTrue(zero.texts.contains(context.getString(R.string.home_metric_cash_in_empty)))
        assertTrue(zero.texts.contains(context.getString(R.string.home_metric_orders_empty)))
    }

    @Test
    fun `independent error state never masks as zero and retries only failed card`() {
        var cashRetryCalls = 0
        var ordersRetryCalls = 0
        var openFinanceCalls = 0
        var openOrdersCalls = 0

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    HomeScreen(
                        uiState = HomeUiState(
                            cashInTodayState = HomeCashInMetricState.Error("Gagal baca"),
                            ordersTodayState = HomeOrdersTodayMetricState.Success(4)
                        ),
                        isFinanceAccessEnabled = true,
                        onNavigateToOrders = { openOrdersCalls += 1 },
                        onNavigateToDestination = {
                            if (it == MainDestination.KEUANGAN) openFinanceCalls += 1
                        },
                        onRetryCashInToday = { cashRetryCalls += 1 },
                        onRetryOrdersToday = { ordersRetryCalls += 1 }
                    )
                }
            }
            activity.setContentView(composeView)
            pumpFrames()

            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)

            assertTrue(tags.contains("home_cash_in_error"))
            assertFalse(texts.contains("Rp 0"))
            assertTrue(texts.contains("4"))

            val cashCard = findNodeByTag(root, "card_actual_cash_today")
            assertNotNull(cashCard)
            cashCard!!.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            pumpFrames()

            assertEquals(1, cashRetryCalls)
            assertEquals(0, ordersRetryCalls)
            assertEquals(0, openFinanceCalls)
            assertEquals(0, openOrdersCalls)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `employee sees cash in amount but cannot navigate to Finance while owner can`() {
        var employeeNavigatedToFinance = false
        val empController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = empController.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    HomeScreen(
                        uiState = HomeUiState(
                            cashInTodayState = HomeCashInMetricState.Success(250_000L),
                            ordersTodayState = HomeOrdersTodayMetricState.Success(5)
                        ),
                        isFinanceAccessEnabled = false,
                        onNavigateToOrders = {},
                        onNavigateToDestination = { dest ->
                            if (dest == MainDestination.KEUANGAN) employeeNavigatedToFinance = true
                        }
                    )
                }
            }
            activity.setContentView(composeView)
            pumpFrames()

            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)
            assertTrue(texts.contains("Rp 250.000"))

            findNodeByTag(root, "card_actual_cash_today")
                ?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            pumpFrames()
            assertFalse(employeeNavigatedToFinance)
        } finally {
            empController.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }

        var ownerNavigatedToFinance = false
        val ownerController = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = ownerController.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    HomeScreen(
                        uiState = HomeUiState(
                            cashInTodayState = HomeCashInMetricState.Success(250_000L),
                            ordersTodayState = HomeOrdersTodayMetricState.Success(5)
                        ),
                        isFinanceAccessEnabled = true,
                        onNavigateToOrders = {},
                        onNavigateToDestination = { dest ->
                            if (dest == MainDestination.KEUANGAN) ownerNavigatedToFinance = true
                        }
                    )
                }
            }
            activity.setContentView(composeView)
            pumpFrames()

            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            findNodeByTag(root, "card_actual_cash_today")
                ?.config?.getOrNull(SemanticsActions.OnClick)?.action?.invoke()
            pumpFrames()
            assertTrue(ownerNavigatedToFinance)
        } finally {
            ownerController.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `recomposition does not repeat refresh while background resume and session switch do`() {
        var refreshCalls = 0
        val tick = mutableIntStateOf(0)
        val sessionKey = mutableStateOf("biz-1:usr-1:sess-1")

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                val ignored = tick.intValue
                LaundryManagementTheme {
                    HomeScreen(
                        uiState = HomeUiState(
                            cashInTodayState = HomeCashInMetricState.Success(ignored.toLong()),
                            ordersTodayState = HomeOrdersTodayMetricState.Success(1)
                        ),
                        refreshSessionKey = sessionKey.value,
                        onRefresh = { refreshCalls += 1 },
                        onNavigateToOrders = {},
                        onNavigateToDestination = {}
                    )
                }
            }
            activity.setContentView(composeView)
            pumpFrames()
            assertEquals(1, refreshCalls)

            // Recomposition must not trigger repeated queries.
            tick.intValue = 1
            pumpFrames()
            tick.intValue = 2
            pumpFrames()
            assertEquals(1, refreshCalls)

            // Returning from background must trigger refresh once.
            controller.pause().stop()
            pumpFrames()
            assertEquals(1, refreshCalls)

            controller.start().resume()
            pumpFrames()
            assertEquals(2, refreshCalls)

            // Switching active session must trigger refresh once.
            sessionKey.value = "biz-2:usr-2:sess-2"
            pumpFrames()
            assertEquals(3, refreshCalls)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun `returning to Beranda from another destination triggers refresh again`() {
        val owner = User(
            id = "usr-owner-home",
            businessId = "biz-1",
            displayName = "Owner",
            phone = null,
            role = UserRole.OWNER,
            status = UserStatus.ACTIVE,
            createdAt = 1_000L,
            lastLoginAt = 1_000L
        )
        val session = UserSession(
            id = "sess-owner-home",
            businessId = "biz-1",
            userId = owner.id,
            deviceId = "dev-1",
            startedAt = 1_000L,
            lastActivityAt = 1_000L,
            lockedAt = null,
            endedAt = null,
            status = UserSessionStatus.ACTIVE
        )
        val destinationState = mutableStateOf(MainDestination.BERANDA)
        var homeRefreshCalls = 0

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    LaundryAppShell(
                        selectedDestination = destinationState.value,
                        onSelectDestination = { destinationState.value = it },
                        homeUiState = HomeUiState(
                            cashInTodayState = HomeCashInMetricState.Success(100_000L),
                            ordersTodayState = HomeOrdersTodayMetricState.Success(2)
                        ),
                        onRefreshHome = { homeRefreshCalls += 1 },
                        selectedOrderFilter = OrderFilter.ALL,
                        onSelectOrderFilter = {},
                        onOpenOrdersWithFilter = {},
                        customerSearchQuery = "",
                        onCustomerSearchQueryChange = {},
                        activeUser = owner,
                        activeSession = session
                    )
                }
            }
            activity.setContentView(composeView)
            pumpFrames(6)
            assertEquals(1, homeRefreshCalls)

            destinationState.value = MainDestination.PESANAN
            pumpFrames(20)
            assertEquals(1, homeRefreshCalls)

            destinationState.value = MainDestination.BERANDA
            pumpFrames(20)
            assertEquals(2, homeRefreshCalls)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "w1024dp-h768dp")
    fun `tablet layout renders both summary cards with real values`() {
        val rendered = renderContent {
            HomeScreen(
                uiState = HomeUiState(
                    cashInTodayState = HomeCashInMetricState.Success(1_250_000L),
                    ordersTodayState = HomeOrdersTodayMetricState.Success(18)
                ),
                isFinanceAccessEnabled = true,
                onNavigateToOrders = {},
                onNavigateToDestination = {}
            )
        }

        assertTrue(rendered.tags.contains("card_actual_cash_today"))
        assertTrue(rendered.tags.contains("card_orders_today"))
        assertTrue(rendered.texts.contains("Uang Masuk Hari Ini"))
        assertTrue(rendered.texts.contains("Rp 1.250.000"))
        assertTrue(rendered.texts.contains("Pesanan Hari Ini"))
        assertTrue(rendered.texts.contains("18"))
    }

    private data class RenderedTree(
        val tags: Set<String>,
        val texts: Set<String>
    )

    private fun renderContent(content: @androidx.compose.runtime.Composable () -> Unit): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    content()
                }
            }
            activity.setContentView(composeView)
            pumpFrames()
            val root = findRootForTest(composeView)!!.semanticsOwner.unmergedRootSemanticsNode
            val tags = mutableSetOf<String>()
            val texts = mutableSetOf<String>()
            collectTagsAndTexts(root, tags, texts)
            return RenderedTree(tags = tags, texts = texts)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun pumpFrames(count: Int = 4) {
        repeat(count) {
            Snapshot.sendApplyNotifications()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun findRootForTest(view: View): RootForTest? {
        if (view is RootForTest) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                val found = findRootForTest(view.getChildAt(index))
                if (found != null) return found
            }
        }
        return null
    }

    private fun collectTagsAndTexts(
        node: SemanticsNode,
        tagsOut: MutableSet<String>,
        textsOut: MutableSet<String>
    ) {
        node.config.getOrNull(SemanticsProperties.TestTag)?.let { tagsOut.add(it) }
        node.config.getOrNull(SemanticsProperties.Text)?.forEach { annotated ->
            textsOut.add(annotated.text)
        }
        node.children.forEach { child -> collectTagsAndTexts(child, tagsOut, textsOut) }
    }

    private fun findNodeByTag(node: SemanticsNode, tag: String): SemanticsNode? {
        if (node.config.getOrNull(SemanticsProperties.TestTag) == tag) return node
        node.children.forEach { child ->
            val found = findNodeByTag(child, tag)
            if (found != null) return found
        }
        return null
    }
}
