package com.nizamkhadijah.laundrymanagement.registration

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
import com.nizamkhadijah.laundrymanagement.data.registration.QrBitmapEncodeResult
import com.nizamkhadijah.laundrymanagement.data.registration.QrBitmapEncoder
import com.nizamkhadijah.laundrymanagement.domain.model.Business
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import com.nizamkhadijah.laundrymanagement.domain.model.RegistrationStatus
import com.nizamkhadijah.laundrymanagement.domain.model.User
import com.nizamkhadijah.laundrymanagement.domain.model.UserRole
import com.nizamkhadijah.laundrymanagement.domain.model.UserStatus
import com.nizamkhadijah.laundrymanagement.domain.registration.DeviceIdentityDerivationResult
import com.nizamkhadijah.laundrymanagement.domain.registration.DeviceIdentityDeriver
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrProtocolResult
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrRequestCodec
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantQrRequestContract
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestRecord
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestResult
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationRequestStatus
import com.nizamkhadijah.laundrymanagement.domain.registration.TenantRegistrationStateSnapshot
import com.nizamkhadijah.laundrymanagement.domain.repository.TenantRegistrationRepository
import com.nizamkhadijah.laundrymanagement.ui.screens.MoreScreen
import com.nizamkhadijah.laundrymanagement.ui.screens.TenantRegistrationQrScreen
import com.nizamkhadijah.laundrymanagement.ui.theme.LaundryManagementTheme
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.TenantRegistrationUiState
import com.nizamkhadijah.laundrymanagement.ui.viewmodel.TenantRegistrationViewModel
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class TenantRegistrationQrScreenUiTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private val baseNow = 1_767_225_600_000L

    private val derived = DeviceIdentityDeriver.deriveFromInstallationId(
        "11111111-2222-4333-8444-555555555555"
    ) as DeviceIdentityDerivationResult.Success

    private fun sampleBusiness(status: RegistrationStatus = RegistrationStatus.LOCAL_ONLY) = Business(
        id = "biz-ui-001",
        centralBusinessId = null,
        businessName = "Zamira UI",
        ownerName = "Ibu Zamira",
        ownerPhone = null,
        businessAddress = null,
        businessStatus = BusinessStatus.ACTIVE,
        registrationStatus = status,
        identityVerifiedAt = if (status == RegistrationStatus.VERIFIED) baseNow else null,
        createdAt = baseNow,
        updatedAt = baseNow
    )

    private fun sampleRequest(
        status: TenantRegistrationRequestStatus = TenantRegistrationRequestStatus.ACTIVE,
        issuedAt: Long = baseNow,
        expiresAt: Long = baseNow + TenantQrRequestContract.MAX_TTL_MILLIS
    ) = TenantRegistrationRequestRecord(
        requestId = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee",
        businessId = "biz-ui-001",
        tenantId = "biz-ui-001",
        deviceId = derived.deviceId,
        deviceFingerprint = derived.deviceFingerprint,
        challengeId = DeviceIdentityDeriver.generateChallengeId(),
        issuedAt = issuedAt,
        expiresAt = expiresAt,
        requestType = TenantQrRequestContract.REQUEST_TYPE_REGISTER_TENANT,
        currentSequence = 0L,
        status = status,
        createdAt = issuedAt,
        updatedAt = issuedAt
    )

    private fun sampleUser(role: UserRole) = User(
        id = "user-1",
        businessId = "biz-ui-001",
        displayName = if (role == UserRole.OWNER) "Owner" else "Kasir",
        phone = null,
        role = role,
        status = UserStatus.ACTIVE,
        createdAt = baseNow,
        lastLoginAt = baseNow
    )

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
    fun `MoreScreen exposes registration button inside license card only for active owner`() {
        val ownerTree = renderComposable {
            MoreScreen(activeUser = sampleUser(UserRole.OWNER))
        }
        assertTrue(ownerTree.tags.contains("more_license_status_card"))
        assertTrue(ownerTree.tags.contains("more_open_tenant_registration_button"))

        val employeeTree = renderComposable {
            MoreScreen(activeUser = sampleUser(UserRole.EMPLOYEE))
        }
        assertTrue(employeeTree.tags.contains("more_license_status_card"))
        assertFalse(employeeTree.tags.contains("more_open_tenant_registration_button"))
    }

    @Test
    fun `TenantRegistrationQrScreen renders initial, active QR without regenerate, expired with regenerate, conflict, and verified states`() {
        val record = sampleRequest()
        val wire = (TenantQrRequestCodec.encodeWire(record.toWirePayload()) as TenantQrProtocolResult.Success).value
        val bitmap = (QrBitmapEncoder.encodeToBitmap(wire, sizePx = 256) as QrBitmapEncodeResult.Success).bitmap

        // Initial empty state
        val emptyTree = renderComposable {
            TenantRegistrationQrScreen(
                uiState = TenantRegistrationUiState(
                    isOpen = true,
                    tenantId = "biz-ui-001",
                    deviceId = derived.deviceId,
                    registrationStatus = RegistrationStatus.LOCAL_ONLY
                ),
                onCreateRequest = {},
                onRegenerateExpiredRequest = {},
                onRefreshExpiry = {},
                onClose = {}
            )
        }
        assertTrue(emptyTree.tags.contains("tenant_reg_create_button"))
        assertFalse(emptyTree.tags.contains("tenant_reg_qr_image"))
        assertFalse(emptyTree.tags.contains("tenant_reg_regenerate_button"))

        // Active unexpired QR state -> QR shown, regenerate HIDDEN
        val activeTree = renderComposable {
            TenantRegistrationQrScreen(
                uiState = TenantRegistrationUiState(
                    isOpen = true,
                    tenantId = "biz-ui-001",
                    deviceId = derived.deviceId,
                    registrationStatus = RegistrationStatus.PENDING,
                    latestRequest = record,
                    qrBitmap = bitmap,
                    activeWirePayload = wire,
                    isRequestExpired = false
                ),
                onCreateRequest = {},
                onRegenerateExpiredRequest = {},
                onRefreshExpiry = {},
                onClose = {}
            )
        }
        assertTrue(activeTree.tags.contains("tenant_reg_qr_image"))
        assertTrue(activeTree.tags.contains("tenant_reg_tenant_id_value"))
        assertTrue(activeTree.tags.contains("tenant_reg_expiry_value"))
        assertFalse(activeTree.tags.contains("tenant_reg_regenerate_button"))

        // Expired state -> QR HIDDEN, regenerate SHOWN
        val expiredTree = renderComposable {
            TenantRegistrationQrScreen(
                uiState = TenantRegistrationUiState(
                    isOpen = true,
                    tenantId = "biz-ui-001",
                    deviceId = derived.deviceId,
                    registrationStatus = RegistrationStatus.PENDING,
                    latestRequest = record.copy(status = TenantRegistrationRequestStatus.EXPIRED),
                    qrBitmap = null,
                    activeWirePayload = null,
                    isRequestExpired = true
                ),
                onCreateRequest = {},
                onRegenerateExpiredRequest = {},
                onRefreshExpiry = {},
                onClose = {}
            )
        }
        assertFalse(expiredTree.tags.contains("tenant_reg_qr_image"))
        assertTrue(expiredTree.tags.contains("tenant_reg_expired_card"))
        assertTrue(expiredTree.tags.contains("tenant_reg_regenerate_button"))

        // Device conflict state
        val conflictTree = renderComposable {
            TenantRegistrationQrScreen(
                uiState = TenantRegistrationUiState(
                    isOpen = true,
                    tenantId = "biz-ui-001",
                    deviceId = derived.deviceId,
                    registrationStatus = RegistrationStatus.LOCAL_ONLY,
                    deviceConflictMessage = "Konflik perangkat utama"
                ),
                onCreateRequest = {},
                onRegenerateExpiredRequest = {},
                onRefreshExpiry = {},
                onClose = {}
            )
        }
        assertTrue(conflictTree.tags.contains("tenant_reg_device_conflict_card"))
        assertFalse(conflictTree.tags.contains("tenant_reg_qr_image"))
        assertFalse(conflictTree.tags.contains("tenant_reg_create_button"))
        assertFalse(conflictTree.tags.contains("tenant_reg_regenerate_button"))

        // Verified state
        val verifiedTree = renderComposable {
            TenantRegistrationQrScreen(
                uiState = TenantRegistrationUiState(
                    isOpen = true,
                    tenantId = "biz-ui-001",
                    deviceId = derived.deviceId,
                    registrationStatus = RegistrationStatus.VERIFIED,
                    isAlreadyVerified = true
                ),
                onCreateRequest = {},
                onRegenerateExpiredRequest = {},
                onRefreshExpiry = {},
                onClose = {}
            )
        }
        assertTrue(verifiedTree.tags.contains("tenant_reg_verified_card"))
        assertFalse(verifiedTree.tags.contains("tenant_reg_qr_image"))
        assertFalse(verifiedTree.tags.contains("tenant_reg_regenerate_button"))
    }

    @Test
    fun `ViewModel does not auto-regenerate expired request on open and encodes bitmap on explicit regenerate`() = runTest(testDispatcher) {
        var createCalls = 0
        var regenerateCalls = 0
        val expiredRecord = sampleRequest(status = TenantRegistrationRequestStatus.EXPIRED)
        val freshRecord = sampleRequest(
            status = TenantRegistrationRequestStatus.ACTIVE,
            issuedAt = baseNow + 700_000L,
            expiresAt = baseNow + 1_300_000L
        )
        val freshWire = (TenantQrRequestCodec.encodeWire(freshRecord.toWirePayload()) as TenantQrProtocolResult.Success).value

        val fakeRepo = object : TenantRegistrationRepository {
            override suspend fun loadCurrentState(): TenantRegistrationRequestResult<TenantRegistrationStateSnapshot> =
                TenantRegistrationRequestResult.Success(
                    TenantRegistrationStateSnapshot(
                        business = sampleBusiness(RegistrationStatus.PENDING),
                        registrationStatus = RegistrationStatus.PENDING,
                        deviceId = derived.deviceId,
                        deviceFingerprint = derived.deviceFingerprint,
                        latestRequest = expiredRecord,
                        activeWirePayload = null
                    )
                )

            override suspend fun createOrReuseRequest(): TenantRegistrationRequestResult<TenantRegistrationStateSnapshot> {
                createCalls++
                return loadCurrentState()
            }

            override suspend fun regenerateExpiredRequest(): TenantRegistrationRequestResult<TenantRegistrationStateSnapshot> {
                regenerateCalls++
                return TenantRegistrationRequestResult.Success(
                    TenantRegistrationStateSnapshot(
                        business = sampleBusiness(RegistrationStatus.PENDING),
                        registrationStatus = RegistrationStatus.PENDING,
                        deviceId = derived.deviceId,
                        deviceFingerprint = derived.deviceFingerprint,
                        latestRequest = freshRecord,
                        activeWirePayload = freshWire
                    )
                )
            }
        }

        val vm = TenantRegistrationViewModel(
            repository = fakeRepo,
            qrBitmapEncoder = { wire -> QrBitmapEncoder.encodeToBitmap(wire, sizePx = 256) },
            encodeDispatcher = testDispatcher,
            utcTimeProvider = { baseNow + 700_000L }
        )

        vm.openScreen()
        advanceUntilIdle()

        assertEquals(0, createCalls)
        assertEquals(0, regenerateCalls)
        assertTrue(vm.uiState.value.isRequestExpired)
        assertNull(vm.uiState.value.qrBitmap)
        assertTrue(vm.uiState.value.canRegenerateExpiredRequest)

        vm.regenerateExpiredRequest()
        advanceUntilIdle()

        assertEquals(1, regenerateCalls)
        assertFalse(vm.uiState.value.isRequestExpired)
        assertNotNull(vm.uiState.value.qrBitmap)
        assertFalse(vm.uiState.value.canRegenerateExpiredRequest)
        assertTrue(vm.uiState.value.canShowActiveQr)
    }

    private data class RenderedTree(val tags: Set<String>)

    private fun renderComposable(content: @androidx.compose.runtime.Composable () -> Unit): RenderedTree {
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
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val tags = mutableSetOf<String>()
            val roots = mutableListOf<RootForTest>()
            collectComposeRoots(activity.window.decorView, roots)
            roots.forEach { root ->
                collectTags(root.semanticsOwner.unmergedRootSemanticsNode, tags)
            }
            return RenderedTree(tags = tags)
        } finally {
            controller.pause().stop().destroy()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun collectComposeRoots(view: View, out: MutableList<RootForTest>) {
        if (view is RootForTest) out.add(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                collectComposeRoots(view.getChildAt(i), out)
            }
        }
    }

    private fun collectTags(node: SemanticsNode, tags: MutableSet<String>) {
        node.config.getOrNull(SemanticsProperties.TestTag)?.let { tags.add(it) }
        node.children.forEach { collectTags(it, tags) }
    }
}
