package com.nizamkhadijah.laundrymanagement.ui.viewmodel

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import com.nizamkhadijah.laundrymanagement.R
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseProvisioningResult
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseProvisioningService
import com.nizamkhadijah.laundrymanagement.domain.license.H2LicenseStatus
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusCategory
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusSnapshot
import com.nizamkhadijah.laundrymanagement.domain.license.H2OrderCreateMode
import com.nizamkhadijah.laundrymanagement.domain.license.H2VerificationFailure
import com.nizamkhadijah.laundrymanagement.ui.screens.MoreScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h2400dp")
class MoreLicenseStatusUiTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Dispatchers.resetMain()
    }

    @Test
    fun `MoreScreen renders all five H2 status categories read-only without fake sync controls`() {
        val scenarios = listOf(
            H2LocalLicenseStatusSnapshot(
                businessId = "biz-1",
                statusCategory = H2LocalLicenseStatusCategory.NOT_AVAILABLE,
                isSigningKeyTrustConfigured = false,
                isSyncEndpointConfigured = false
            ) to context.getString(R.string.more_license_status_not_available),
            H2LocalLicenseStatusSnapshot(
                businessId = "biz-1",
                statusCategory = H2LocalLicenseStatusCategory.VALID,
                orderCreateMode = H2OrderCreateMode.UNLIMITED,
                packageCode = "ZAMIRA_PRO",
                licenseVersion = 2L,
                effectiveOfflineExpiresAtMillis = 1_750_000_000_000L,
                isSigningKeyTrustConfigured = true,
                isSyncEndpointConfigured = true
            ) to context.getString(R.string.more_license_status_valid),
            H2LocalLicenseStatusSnapshot(
                businessId = "biz-1",
                statusCategory = H2LocalLicenseStatusCategory.EXPIRED,
                failure = H2VerificationFailure.OfflineValidationWindowExpired(1000L, 2000L),
                isSigningKeyTrustConfigured = true,
                isSyncEndpointConfigured = false
            ) to context.getString(R.string.more_license_status_expired),
            H2LocalLicenseStatusSnapshot(
                businessId = "biz-1",
                statusCategory = H2LocalLicenseStatusCategory.REVOKED_OR_SUSPENDED,
                failure = H2VerificationFailure.LicenseStatusNotActive(
                    H2LicenseStatus.REVOKED,
                    "License status is REVOKED"
                ),
                isSigningKeyTrustConfigured = true,
                isSyncEndpointConfigured = false
            ) to context.getString(R.string.more_license_status_revoked),
            H2LocalLicenseStatusSnapshot(
                businessId = "biz-1",
                statusCategory = H2LocalLicenseStatusCategory.INVALID,
                failure = H2VerificationFailure.InvalidSignature("Invalid signature"),
                isSigningKeyTrustConfigured = true,
                isSyncEndpointConfigured = false
            ) to context.getString(R.string.more_license_status_invalid)
        )

        scenarios.forEach { (snapshot, expectedTitle) ->
            val rendered = renderMoreScreen(LocalLicenseUiState(isLoading = false, snapshot = snapshot))
            assertTrue("Missing license card for ${snapshot.statusCategory}", rendered.tags.contains("more_license_status_card"))
            assertTrue("Missing status text '$expectedTitle'", rendered.texts.contains(expectedTitle))
            if (!snapshot.isSigningKeyTrustConfigured || !snapshot.isSyncEndpointConfigured) {
                assertTrue(
                    "Missing unconfigured infra notice for ${snapshot.statusCategory}",
                    rendered.tags.contains("more_license_status_infra_note")
                )
            } else {
                assertFalse(
                    "Infra notice should hide when trust & endpoint configured",
                    rendered.tags.contains("more_license_status_infra_note")
                )
                assertTrue(rendered.texts.contains("ZAMIRA_PRO"))
                assertTrue(rendered.texts.contains("v2"))
            }
            assertFalse(
                "Read-only license card must never show a fake sync button",
                rendered.texts.any { it.contains("Sinkronkan", ignoreCase = true) }
            )
        }
    }

    @Test
    fun `LicenseStatusViewModel loads snapshot and resets cleanly on session change`() = runTest(testDispatcher) {
        val fakeService = object : H2LicenseProvisioningService {
            override suspend fun syncLocalBusinessLicense(
                businessId: String,
                centralLicenseId: String?
            ): H2LicenseProvisioningResult = H2LicenseProvisioningResult.ServerIntegrationUnavailable("unconfigured")

            override suspend fun inspectLocalLicenseStatus(
                businessId: String,
                centralLicenseId: String?
            ): H2LocalLicenseStatusSnapshot = H2LocalLicenseStatusSnapshot(
                businessId = businessId,
                statusCategory = H2LocalLicenseStatusCategory.VALID,
                orderCreateMode = H2OrderCreateMode.PARTNER_CREDIT,
                packageCode = "MITRA_STARTER",
                licenseVersion = 1L,
                isSigningKeyTrustConfigured = true,
                isSyncEndpointConfigured = false
            )
        }

        val viewModel = LicenseStatusViewModel(fakeService)
        viewModel.refresh("biz-vm-1")
        advanceUntilIdle()

        val loaded = viewModel.uiState.value
        assertFalse(loaded.isLoading)
        assertEquals(H2LocalLicenseStatusCategory.VALID, loaded.snapshot?.statusCategory)
        assertEquals("MITRA_STARTER", loaded.snapshot?.packageCode)

        viewModel.resetForSessionChange()
        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(null, viewModel.uiState.value.snapshot)
    }

    private data class RenderedTree(
        val tags: Set<String>,
        val texts: Set<String>
    )

    private fun renderMoreScreen(licenseUiState: LocalLicenseUiState): RenderedTree {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = controller.get()
            val composeView = ComposeView(activity)
            composeView.setContent {
                LaundryManagementTheme {
                    MoreScreen(licenseUiState = licenseUiState)
                }
            }
            activity.setContentView(composeView)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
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
}
