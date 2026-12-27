package com.nizamkhadijah.laundrymanagement.debuglicense

import android.database.sqlite.SQLiteException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.nizamkhadijah.laundrymanagement.data.local.database.DatabaseMaintenanceInProgressException
import com.nizamkhadijah.laundrymanagement.domain.license.H2LocalLicenseStatusCategory
import com.nizamkhadijah.laundrymanagement.domain.model.BusinessStatus
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal sealed interface DebugProvisioningFeedback {
    data class Success(
        val businessName: String,
        val businessId: String,
        val modeName: String,
        val licenseVersion: Long,
        val signingKeyId: String
    ) : DebugProvisioningFeedback

    data class Failure(
        val reason: String
    ) : DebugProvisioningFeedback
}

internal data class DebugTestLicenseUiState(
    val isLoading: Boolean = true,
    val isIssuing: Boolean = false,
    val snapshot: DebugTestLicenseSnapshot = DebugTestLicenseSnapshot(),
    val feedback: DebugProvisioningFeedback? = null
) {
    val canIssue: Boolean
        get() = !isLoading &&
            !isIssuing &&
            snapshot.business != null &&
            snapshot.business.businessStatus == BusinessStatus.ACTIVE.name &&
            snapshot.keystoreError == null
}

internal class DebugTestLicenseViewModel(
    private val issuerProvider: () -> DebugTestLicenseIssuer?,
    private val onLicenseStateChanged: () -> Unit = {}
) : ViewModel() {

    private val _uiState = MutableStateFlow(DebugTestLicenseUiState())
    val uiState: StateFlow<DebugTestLicenseUiState> = _uiState.asStateFlow()

    private val loadVersion = AtomicLong(0L)

    fun refresh(targetBusinessId: String?) {
        val issuer = issuerProvider() ?: run {
            _uiState.value = DebugTestLicenseUiState(
                isLoading = false,
                feedback = DebugProvisioningFeedback.Failure(
                    "Komponen database atau verifikator H2 belum siap."
                )
            )
            return
        }
        val version = loadVersion.incrementAndGet()
        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            try {
                val snapshot = issuer.inspectCurrentState(targetBusinessId)
                if (loadVersion.get() != version) return@launch
                _uiState.update { current ->
                    current.copy(
                        isLoading = false,
                        snapshot = snapshot,
                        feedback = if (snapshot.keystoreError != null) {
                            DebugProvisioningFeedback.Failure(snapshot.keystoreError)
                        } else {
                            current.feedback
                        }
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: DatabaseMaintenanceInProgressException) {
                if (loadVersion.get() == version) {
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            feedback = DebugProvisioningFeedback.Failure(
                                "Pemeriksaan lisensi uji sementara ditunda karena maintenance/backup database sedang aktif."
                            )
                        )
                    }
                }
            } catch (_: SQLiteException) {
                if (loadVersion.get() == version) {
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            feedback = DebugProvisioningFeedback.Failure(
                                "Gagal membaca status lisensi uji lokal dari SQLite."
                            )
                        )
                    }
                }
            } catch (_: IllegalStateException) {
                if (loadVersion.get() == version) {
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            feedback = DebugProvisioningFeedback.Failure(
                                "Status internal pemeriksa lisensi uji tidak valid."
                            )
                        )
                    }
                }
            }
        }
    }

    fun issueAndVerifyTestLicense(targetBusinessId: String?) {
        val issuer = issuerProvider() ?: run {
            _uiState.update {
                it.copy(
                    isIssuing = false,
                    feedback = DebugProvisioningFeedback.Failure(
                        "Komponen database atau verifikator H2 belum siap."
                    )
                )
            }
            return
        }
        val version = loadVersion.incrementAndGet()
        _uiState.update { it.copy(isIssuing = true, feedback = null) }
        viewModelScope.launch {
            try {
                val issueResult = issuer.issueAndVerifyTestLicense(targetBusinessId)
                val latestSnapshot = issuer.inspectCurrentState(targetBusinessId)
                if (loadVersion.get() != version) return@launch

                val nextFeedback = when (issueResult) {
                    is DebugTestLicenseIssueResult.IssuedAndVerified -> {
                        if (latestSnapshot.statusCategory == H2LocalLicenseStatusCategory.VALID) {
                            DebugProvisioningFeedback.Success(
                                businessName = issueResult.business.businessName,
                                businessId = issueResult.business.id,
                                modeName = issueResult.verifiedEntitlement.orderCreateMode.name,
                                licenseVersion = issueResult.verifiedEntitlement.licenseVersion,
                                signingKeyId = issueResult.signingKeyId
                            )
                        } else {
                            DebugProvisioningFeedback.Failure(
                                "Lisensi tersimpan tetapi pembacaan status tidak mengembalikan VALID."
                            )
                        }
                    }
                    is DebugTestLicenseIssueResult.Rejected -> {
                        DebugProvisioningFeedback.Failure(issueResult.userSafeReason)
                    }
                }

                onLicenseStateChanged()
                _uiState.value = DebugTestLicenseUiState(
                    isLoading = false,
                    isIssuing = false,
                    snapshot = latestSnapshot,
                    feedback = nextFeedback
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: DatabaseMaintenanceInProgressException) {
                if (loadVersion.get() == version) {
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isIssuing = false,
                            feedback = DebugProvisioningFeedback.Failure(
                                "Penerbitan lisensi uji sementara ditolak karena maintenance/backup database sedang aktif."
                            )
                        )
                    }
                }
            } catch (_: SQLiteException) {
                if (loadVersion.get() == version) {
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isIssuing = false,
                            feedback = DebugProvisioningFeedback.Failure(
                                "Gagal mengakses SQLite saat menerbitkan atau memverifikasi lisensi uji."
                            )
                        )
                    }
                }
            } catch (_: IllegalStateException) {
                if (loadVersion.get() == version) {
                    _uiState.update { current ->
                        current.copy(
                            isLoading = false,
                            isIssuing = false,
                            feedback = DebugProvisioningFeedback.Failure(
                                "Terjadi status tidak valid saat menerbitkan atau memverifikasi lisensi uji."
                            )
                        )
                    }
                }
            }
        }
    }

    class Factory(
        private val issuerProvider: () -> DebugTestLicenseIssuer?,
        private val onLicenseStateChanged: () -> Unit = {}
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(DebugTestLicenseViewModel::class.java)) {
                return DebugTestLicenseViewModel(
                    issuerProvider = issuerProvider,
                    onLicenseStateChanged = onLicenseStateChanged
                ) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
