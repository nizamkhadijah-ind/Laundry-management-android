package com.nizamkhadijah.laundrymanagement

import android.app.Application
import androidx.annotation.VisibleForTesting
import com.nizamkhadijah.laundrymanagement.data.backup.ColdStartActivationOutcome
import com.nizamkhadijah.laundrymanagement.data.backup.ColdStartRestoreActivationManager
import com.nizamkhadijah.laundrymanagement.di.AppContainer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ColdStartStartupGateState {
    data class Ready(val outcome: ColdStartActivationOutcome) : ColdStartStartupGateState

    data class Blocked(
        val outcome: ColdStartActivationOutcome,
        val title: String,
        val message: String,
        val canRetryRecovery: Boolean = true,
        val isRetrying: Boolean = false
    ) : ColdStartStartupGateState
}

class ZamiraWashApplication : Application() {
    @Volatile
    private var testActivationManagerOverride: ColdStartRestoreActivationManager? = null

    private val defaultActivationManager: ColdStartRestoreActivationManager by lazy {
        ColdStartRestoreActivationManager(applicationContext)
    }

    val coldStartRestoreActivationManager: ColdStartRestoreActivationManager
        get() = testActivationManagerOverride ?: defaultActivationManager

    private val appContainerLock = Any()
    private val recoveryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedAppContainer: AppContainer? = null

    @Volatile
    private var appContainerCreated: Boolean = false

    @Volatile
    private var appLockRegistered: Boolean = false

    private val _startupGateState = MutableStateFlow<ColdStartStartupGateState>(
        ColdStartStartupGateState.Ready(ColdStartActivationOutcome.NoPendingActivation)
    )
    val startupGateState: StateFlow<ColdStartStartupGateState> = _startupGateState.asStateFlow()

    val appContainer: AppContainer
        get() = synchronized(appContainerLock) {
            val currentGate = _startupGateState.value
            check(currentGate is ColdStartStartupGateState.Ready) {
                "AppContainer dan database lokal diblokir karena pemulihan startup gagal atau belum selesai: $currentGate"
            }
            cachedAppContainer ?: AppContainer(
                context = applicationContext,
                coldStartRestoreActivationManager = coldStartRestoreActivationManager
            ).also { created ->
                cachedAppContainer = created
                appContainerCreated = true
            }
        }

    fun isAppContainerInitialized(): Boolean = appContainerCreated

    override fun onCreate() {
        super.onCreate()
        // Execute pending cold-start restore activation / crash recovery strictly BEFORE
        // AppContainer or AppDatabase initializes.
        evaluateAndApplyColdStartGate()
    }

    @Synchronized
    fun evaluateAndApplyColdStartGate(): ColdStartStartupGateState {
        val gate = try {
            mapOutcomeToGateState(coldStartRestoreActivationManager.executeOnApplicationCreate())
        } catch (e: Exception) {
            val reason = e.message ?: "Terjadi kesalahan saat memeriksa pemulihan startup."
            ColdStartStartupGateState.Blocked(
                outcome = ColdStartActivationOutcome.BlockedCorruptJournal(reason),
                title = getString(R.string.startup_recovery_rollback_failed_title),
                message = reason,
                canRetryRecovery = true
            )
        }
        _startupGateState.value = gate
        if (gate is ColdStartStartupGateState.Ready) {
            ensureAppLockRegistered()
            appContainer.scheduleStartupReminderEvaluation()
        }
        return gate
    }

    fun retryColdStartRecovery(dispatcher: CoroutineDispatcher = Dispatchers.IO) {
        val current = _startupGateState.value as? ColdStartStartupGateState.Blocked ?: return
        if (current.isRetrying) return
        _startupGateState.value = current.copy(isRetrying = true)
        recoveryScope.launch(dispatcher) {
            evaluateAndApplyColdStartGate()
        }
    }

    @VisibleForTesting
    internal fun retryColdStartRecoveryBlocking(): ColdStartStartupGateState {
        return evaluateAndApplyColdStartGate()
    }

    @VisibleForTesting
    internal fun resetStartupGateForTesting(
        manager: ColdStartRestoreActivationManager? = null
    ) {
        synchronized(appContainerLock) {
            cachedAppContainer = null
            appContainerCreated = false
            appLockRegistered = false
        }
        testActivationManagerOverride = manager
        evaluateAndApplyColdStartGate()
    }

    private fun ensureAppLockRegistered() {
        if (!appLockRegistered) {
            appContainer.appLockCoordinator.registerWithApplication(this)
            appLockRegistered = true
        }
    }

    private fun mapOutcomeToGateState(outcome: ColdStartActivationOutcome): ColdStartStartupGateState {
        return when (outcome) {
            ColdStartActivationOutcome.NoPendingActivation,
            is ColdStartActivationOutcome.ActivatedAwaitingHealthCheck,
            is ColdStartActivationOutcome.RolledBack,
            is ColdStartActivationOutcome.TerminalCleanupCompleted -> {
                ColdStartStartupGateState.Ready(outcome)
            }
            is ColdStartActivationOutcome.BlockedCorruptJournal -> {
                ColdStartStartupGateState.Blocked(
                    outcome = outcome,
                    title = getString(R.string.startup_recovery_corrupt_title),
                    message = outcome.reason,
                    canRetryRecovery = false
                )
            }
            is ColdStartActivationOutcome.BlockedSidecarWithoutPrimary -> {
                ColdStartStartupGateState.Blocked(
                    outcome = outcome,
                    title = getString(R.string.startup_recovery_sidecar_title),
                    message = outcome.reason,
                    canRetryRecovery = true
                )
            }
            is ColdStartActivationOutcome.FailedRollbackError -> {
                ColdStartStartupGateState.Blocked(
                    outcome = outcome,
                    title = getString(R.string.startup_recovery_rollback_failed_title),
                    message = outcome.outcome.message,
                    canRetryRecovery = true
                )
            }
        }
    }
}
