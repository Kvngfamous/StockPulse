package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AlertPrefs
import com.example.data.AlertSettings
import com.example.data.AndroidHelpers
import com.example.data.AppLang
import com.example.data.AppState
import com.example.data.BranchRecord
import com.example.data.InventoryAlertEngine
import com.example.data.InventoryAlertsSnapshot
import com.example.data.BusinessBackupAndMigration
import com.example.data.BusinessInviteRecord
import com.example.data.BusinessMemberRecord
import com.example.data.BusinessRecord
import com.example.data.BusinessRole
import com.example.data.BusinessWorkspaceRepository
import com.example.data.CreatedWhatsappPairing
import com.example.data.StaffManagementRepository
import com.example.data.WhatsappLinkRecord
import com.example.data.WhatsappLinksRepository
import com.example.data.CartLine
import com.example.data.CashSubTab
import com.example.data.CashbackTx
import com.example.data.CountSubTab
import com.example.data.Customer
import com.example.data.DayClose
import com.example.data.Expense
import com.example.data.FirestoreRepository
import com.example.data.FormatUtils
import com.example.data.LedgerEntry
import com.example.data.LegacyBackupSnapshot
import com.example.data.MainTab
import com.example.data.MigrationReport
import com.example.data.PaymentMethod
import com.example.data.PriceTier
import com.example.data.SaleReceiptData
import com.example.data.SaleRecord
import com.example.data.SkuItem
import com.example.data.StockRemainingInfo
import com.example.data.StockTakeItem
import com.example.data.StockTakeSession
import com.example.data.Supplier
import com.example.data.VoiceFeedback
import com.example.data.VoiceParser
import com.example.data.WorkspaceMode
import com.example.data.WorkspacePrefs
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

sealed interface ActiveModal {
    data object Checkout : ActiveModal
    data class Receipt(val data: SaleReceiptData) : ActiveModal
    data class SkuForm(val skuId: Int? = null, val prefillBarcode: String = "") : ActiveModal
    data class Restock(val skuId: Int) : ActiveModal
    data object MarketRun : ActiveModal
    data object BulkPaste : ActiveModal
    data object NewStockTake : ActiveModal
    data class DebtPay(val kind: String, val partyId: Int) : ActiveModal // cust, supp, wallet
    data class AddParty(val kind: String) : ActiveModal // cust, supp
    data object Settings : ActiveModal
    data object BusinessMigration : ActiveModal
    data object StaffManagement : ActiveModal
    data object JoinBusiness : ActiveModal
    data object WhatsAppAssistant : ActiveModal
    data class InventoryAlerts(val initialFilter: String = "ALL") : ActiveModal
    data object VoicePhraseInput : ActiveModal
    data class ConfirmAction(
        val title: String,
        val message: String,
        val confirmLabel: String,
        val onConfirm: () -> Unit,
    ) : ActiveModal
    data class PinPrompt(
        val actionDescription: String,
        val onSuccess: () -> Unit,
    ) : ActiveModal
    data class ReturnEmpty(val customerId: Int) : ActiveModal
}

sealed interface UiEvent {
    data class Toast(val message: String) : UiEvent
    data class OpenUrl(val url: String) : UiEvent
    data class ShareText(val title: String, val text: String) : UiEvent
    data class PrintReceipt(val jobName: String, val text: String) : UiEvent
    data class PrintRawBt(val lines: List<com.example.data.ReceiptLine>) : UiEvent
    data class SaveFile(val filename: String, val mimeType: String, val content: String) : UiEvent
    data object TriggerVibration : UiEvent
    data class EvaluateAlerts(val force: Boolean = false) : UiEvent
    data class ScheduleAlertReminder(val settings: AlertSettings) : UiEvent
}

enum class SyncStatus { SYNCED, SYNCING, OFFLINE }

data class CheckoutDraft(
    val method: PaymentMethod = PaymentMethod.CASH,
    val emptyAction: String = "RETURNED", // RETURNED or OWES
    val splitCash: String = "0",
    val splitBank: String = "0",
    val selectedCustomerId: Int = 0,
    val newCustomerName: String = "",
    val newCustomerPhone: String = "",
    val walkInNote: String = "",
    val cashierName: String = "",
    val isPushingPos: Boolean = false,
)

data class WorkspaceUiState(
    val mode: WorkspaceMode = WorkspaceMode.LEGACY,
    val business: BusinessRecord? = null,
    val branches: List<BranchRecord> = emptyList(),
    val activeBranchId: String = "main",
    val activeRole: BusinessRole = BusinessRole.OWNER,
    val members: List<BusinessMemberRecord> = emptyList(),
    val invites: List<BusinessInviteRecord> = emptyList(),
    val lastCreatedInvite: BusinessInviteRecord? = null,
    val isManagingStaff: Boolean = false,
    val staffError: String? = null,
    val whatsappLinks: List<WhatsappLinkRecord> = emptyList(),
    val lastCreatedWhatsappPairing: CreatedWhatsappPairing? = null,
    val isManagingWhatsapp: Boolean = false,
    val whatsappError: String? = null,
    val legacyCounts: Map<String, Long> = emptyMap(),
    val latestBackup: LegacyBackupSnapshot? = null,
    val lastReport: MigrationReport? = null,
    val isCheckingStatus: Boolean = false,
    val isMigrating: Boolean = false,
    val isCreatingBranch: Boolean = false,
    val migrationError: String? = null,
) {
    val activeBranch: BranchRecord?
        get() = branches.firstOrNull { it.branchId == activeBranchId } ?: branches.firstOrNull()
    val totalLegacyRecords: Long get() = legacyCounts.values.sum()
    val isVerifiedBusinessReady: Boolean
        get() = business != null && business.migrationStatus == "VERIFIED"
}

data class MainUiState(
    val isLoaded: Boolean = false,
    val appState: AppState = AppState(),
    val workspace: WorkspaceUiState = WorkspaceUiState(),
    val currentTab: MainTab = MainTab.HOME,
    val countSubTab: CountSubTab = CountSubTab.COUNT,
    val cashSubTab: CashSubTab = CashSubTab.TILL,
    val priceTier: PriceTier = PriceTier.RETAIL,
    val posSearch: String = "",
    val posCategory: String = "",
    val skuSearch: String = "",
    val skuCategory: String = "",
    val skuAlertFilter: String = "", // "", LOW, EXP
    val cart: List<CartLine> = emptyList(),
    val checkoutDraft: CheckoutDraft = CheckoutDraft(),
    val voiceFeedback: VoiceFeedback? = null,
    val isListeningVoice: Boolean = false,
    val highlightedSkuId: Int? = null,
    val activeModal: ActiveModal? = null,
    val toastMessage: String? = null,
    val syncError: String? = null,
    val syncStatus: SyncStatus = SyncStatus.SYNCING,
    val lastSyncedAt: String = "",
    val userEmail: String = "",
    val userDisplayName: String = "",
    val alertSettings: AlertSettings = AlertSettings(),
    val alertsSnapshot: InventoryAlertsSnapshot = InventoryAlertEngine.compute(AppState(), 14),
)

class StockPulseViewModel(
    private val repository: FirestoreRepository,
    private val currentUserId: String,
    private val userEmail: String = "",
    private val userDisplayName: String = "",
    private val businessRepo: BusinessWorkspaceRepository? = null,
    private val migrationHelper: BusinessBackupAndMigration? = null,
    private val workspacePrefs: WorkspacePrefs? = null,
    private val staffRepo: StaffManagementRepository? = null,
    private val whatsappRepo: WhatsappLinksRepository? = null,
    private val alertPrefs: AlertPrefs? = null,
) : ViewModel() {

    private val initialAlertSettings = alertPrefs?.loadSettings() ?: AlertSettings()
    private val _uiState = MutableStateFlow(
        MainUiState(
            userEmail = userEmail,
            userDisplayName = userDisplayName,
            alertSettings = initialAlertSettings,
            alertsSnapshot = InventoryAlertEngine.compute(AppState(), initialAlertSettings.slowMovingDays),
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private val syncMutex = Mutex()
    private val pendingSyncCount = AtomicInteger(0)
    private var observerJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureProfile(currentUserId).onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoaded = true,
                        syncStatus = SyncStatus.OFFLINE,
                        syncError = friendlyFirestoreError(err),
                    )
                }
            }
            val saved = workspacePrefs?.load(currentUserId)
            val discoveredCtx = businessRepo?.discoverBusinessContext(
                userId = currentUserId,
                preferredBusinessId = saved?.businessId.orEmpty(),
            )?.getOrNull()

            if (discoveredCtx != null) {
                val chosenBranch = discoveredCtx.branches.firstOrNull {
                    it.branchId == saved?.branchId
                }?.branchId ?: discoveredCtx.branches.firstOrNull()?.branchId ?: "main"
                val shouldUseBiz = saved?.mode == WorkspaceMode.BUSINESS &&
                    discoveredCtx.branches.isNotEmpty()
                _uiState.update {
                    it.copy(
                        workspace = it.workspace.copy(
                            mode = if (shouldUseBiz) WorkspaceMode.BUSINESS else WorkspaceMode.LEGACY,
                            business = discoveredCtx.business,
                            branches = discoveredCtx.branches,
                            activeBranchId = chosenBranch,
                            activeRole = BusinessRole.fromRaw(discoveredCtx.member.role),
                            members = discoveredCtx.members,
                        )
                    )
                }
                if (shouldUseBiz) {
                    attachBusinessObserver(discoveredCtx.business.businessId, chosenBranch)
                } else {
                    attachLegacyObserver()
                }
            } else {
                attachLegacyObserver()
            }
        }
    }

    private fun attachLegacyObserver() {
        observerJob?.cancel()
        _uiState.update { it.copy(syncStatus = SyncStatus.SYNCING, syncError = null) }
        observerJob = viewModelScope.launch {
            try {
                repository.observeAppState(currentUserId).collect { loaded ->
                    val timeNow = FormatUtils.nowStr().takeLast(5)
                    if (pendingSyncCount.get() == 0) {
                        _uiState.update {
                            val snap = InventoryAlertEngine.compute(loaded, it.alertSettings.slowMovingDays)
                            it.copy(
                                isLoaded = true,
                                appState = loaded,
                                alertsSnapshot = snap,
                                syncError = null,
                                syncStatus = SyncStatus.SYNCED,
                                lastSyncedAt = timeNow,
                            )
                        }
                        _events.tryEmit(UiEvent.EvaluateAlerts(force = false))
                    } else if (!_uiState.value.isLoaded) {
                        _uiState.update { it.copy(isLoaded = true, syncStatus = SyncStatus.SYNCING) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val rootCause = generateSequence<Throwable>(e) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull() ?: e
                _uiState.update {
                    it.copy(
                        isLoaded = true,
                        syncStatus = SyncStatus.OFFLINE,
                        syncError = friendlyFirestoreError(rootCause),
                    )
                }
            }
        }
    }

    private fun attachBusinessObserver(businessId: String, branchId: String) {
        val repo = businessRepo ?: run {
            attachLegacyObserver()
            return
        }
        observerJob?.cancel()
        _uiState.update { it.copy(syncStatus = SyncStatus.SYNCING, syncError = null) }
        observerJob = viewModelScope.launch {
            try {
                repo.observeBranchAppState(
                    businessId = businessId,
                    branchId = branchId,
                    uid = currentUserId,
                    localFallback = { _uiState.value.appState },
                ).collect { loaded ->
                    val timeNow = FormatUtils.nowStr().takeLast(5)
                    if (pendingSyncCount.get() == 0) {
                        _uiState.update {
                            val snap = InventoryAlertEngine.compute(loaded, it.alertSettings.slowMovingDays)
                            it.copy(
                                isLoaded = true,
                                appState = loaded,
                                alertsSnapshot = snap,
                                syncError = null,
                                syncStatus = SyncStatus.SYNCED,
                                lastSyncedAt = timeNow,
                            )
                        }
                        _events.tryEmit(UiEvent.EvaluateAlerts(force = false))
                    } else if (!_uiState.value.isLoaded) {
                        _uiState.update { it.copy(isLoaded = true, syncStatus = SyncStatus.SYNCING) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val rootCause = generateSequence<Throwable>(e) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull() ?: e
                _uiState.update {
                    it.copy(
                        isLoaded = true,
                        syncStatus = SyncStatus.OFFLINE,
                        syncError = friendlyFirestoreError(rootCause),
                    )
                }
            }
        }
    }

    fun openBusinessMigration() {
        requireOwner("open Backup & Migration") {
            _uiState.update { it.copy(activeModal = ActiveModal.BusinessMigration) }
            refreshMigrationStatus()
        }
    }

    fun refreshMigrationStatus() {
        val repo = businessRepo ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(workspace = it.workspace.copy(isCheckingStatus = true, migrationError = null))
            }
            val legacyRes = repo.fetchLegacySummary(currentUserId)
            val bizRes = repo.discoverBusinessContext(
                userId = currentUserId,
                preferredBusinessId = _uiState.value.workspace.business?.businessId.orEmpty(),
            )
            val errMsg = legacyRes.exceptionOrNull()?.let { friendlyFirestoreError(it) }
                ?: bizRes.exceptionOrNull()?.let { friendlyFirestoreError(it) }
            val legacy = legacyRes.getOrNull()
            val bizCtx = bizRes.getOrNull()
            _uiState.update { cur ->
                val curWs = cur.workspace
                val nextBranchId = if (bizCtx != null && bizCtx.branches.any { it.branchId == curWs.activeBranchId }) {
                    curWs.activeBranchId
                } else bizCtx?.branches?.firstOrNull()?.branchId ?: curWs.activeBranchId
                cur.copy(
                    workspace = curWs.copy(
                        isCheckingStatus = false,
                        legacyCounts = legacy?.counts ?: curWs.legacyCounts,
                        latestBackup = legacy?.latestBackup ?: curWs.latestBackup,
                        business = bizCtx?.business ?: curWs.business,
                        branches = bizCtx?.branches ?: curWs.branches,
                        members = bizCtx?.members ?: curWs.members,
                        activeRole = bizCtx?.member?.role?.let { BusinessRole.fromRaw(it) } ?: curWs.activeRole,
                        activeBranchId = nextBranchId,
                        migrationError = errMsg,
                    )
                )
            }
        }
    }

    fun runCloudBackupOnly() {
        val helper = migrationHelper ?: return
        if (_uiState.value.workspace.isMigrating) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(workspace = it.workspace.copy(isMigrating = true, migrationError = null))
            }
            helper.recordLegacyBackup(currentUserId)
                .onSuccess { snapshot ->
                    _uiState.update {
                        it.copy(
                            workspace = it.workspace.copy(
                                isMigrating = false,
                                latestBackup = snapshot,
                                legacyCounts = snapshot.collectionCounts,
                            )
                        )
                    }
                    emitToast("Cloud backup saved (${snapshot.totalRecords} records)")
                }
                .onFailure { err ->
                    val msg = friendlyFirestoreError(err)
                    _uiState.update {
                        it.copy(workspace = it.workspace.copy(isMigrating = false, migrationError = msg))
                    }
                    emitToast("Backup failed: $msg")
                }
        }
    }

    fun runBackupAndMigrate(branchName: String = "Main Branch") {
        val helper = migrationHelper ?: return
        if (_uiState.value.workspace.isMigrating) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(workspace = it.workspace.copy(isMigrating = true, migrationError = null))
            }
            helper.migrateLegacyUserToBusiness(
                userId = currentUserId,
                ownerDisplayName = userDisplayName.ifBlank { "Owner" },
                branchName = branchName.trim().ifBlank { "Main Branch" },
            ).onSuccess { report ->
                val bizCtx = businessRepo?.discoverBusinessContext(currentUserId, report.businessId)?.getOrNull()
                val legacy = businessRepo?.fetchLegacySummary(currentUserId)?.getOrNull()
                _uiState.update { cur ->
                    val curWs = cur.workspace
                    cur.copy(
                        workspace = curWs.copy(
                            isMigrating = false,
                            lastReport = report,
                            business = bizCtx?.business ?: curWs.business,
                            branches = bizCtx?.branches ?: curWs.branches,
                            members = bizCtx?.members ?: curWs.members,
                            activeBranchId = report.branchId,
                            activeRole = bizCtx?.member?.role?.let { BusinessRole.fromRaw(it) } ?: BusinessRole.OWNER,
                            latestBackup = legacy?.latestBackup ?: curWs.latestBackup,
                            legacyCounts = legacy?.counts ?: report.sourceCounts,
                            migrationError = if (report.verified) null else "Some collection counts differed. Please retry migration.",
                        )
                    )
                }
                if (report.verified) emitToast("Backup & migration VERIFIED! Original data untouched.")
                else emitToast("Migration copied with count mismatch. Check details.")
            }.onFailure { err ->
                val msg = friendlyFirestoreError(err)
                _uiState.update {
                    it.copy(workspace = it.workspace.copy(isMigrating = false, migrationError = msg))
                }
                emitToast("Migration failed: $msg")
            }
        }
    }

    fun switchWorkspaceMode(target: WorkspaceMode) {
        val ws = _uiState.value.workspace
        if (target == WorkspaceMode.BUSINESS) {
            val biz = ws.business
            if (biz == null || biz.migrationStatus != "VERIFIED") {
                emitToast("Complete & verify migration before switching to Business Mode.")
                return
            }
            val branchId = ws.activeBranch?.branchId ?: biz.defaultBranchId.ifBlank { "main" }
            workspacePrefs?.save(currentUserId, WorkspaceMode.BUSINESS, biz.businessId, branchId)
            _uiState.update {
                it.copy(
                    cart = emptyList(),
                    workspace = it.workspace.copy(mode = WorkspaceMode.BUSINESS, activeBranchId = branchId),
                )
            }
            attachBusinessObserver(biz.businessId, branchId)
            emitToast("Switched to Business Mode (${ws.activeBranch?.name ?: "Main Branch"})")
        } else {
            workspacePrefs?.save(currentUserId, WorkspaceMode.LEGACY, ws.business?.businessId.orEmpty(), ws.activeBranchId)
            _uiState.update {
                it.copy(
                    cart = emptyList(),
                    workspace = it.workspace.copy(mode = WorkspaceMode.LEGACY),
                )
            }
            attachLegacyObserver()
            emitToast("Switched back to Legacy Single-Shop Mode")
        }
    }

    fun switchBranch(branchId: String) {
        val ws = _uiState.value.workspace
        val biz = ws.business ?: return
        val branch = ws.branches.firstOrNull { it.branchId == branchId } ?: return
        workspacePrefs?.save(currentUserId, WorkspaceMode.BUSINESS, biz.businessId, branch.branchId)
        _uiState.update {
            it.copy(
                cart = emptyList(),
                workspace = it.workspace.copy(mode = WorkspaceMode.BUSINESS, activeBranchId = branch.branchId),
            )
        }
        attachBusinessObserver(biz.businessId, branch.branchId)
        emitToast("Active branch: ${branch.name}")
    }

    fun createBranch(name: String, code: String, address: String, phone: String) {
        val repo = businessRepo ?: return
        val ws = _uiState.value.workspace
        val biz = ws.business ?: return
        if (ws.activeRole != BusinessRole.OWNER) {
            emitToast("Only the business Owner can create branches.")
            return
        }
        if (name.trim().isBlank()) {
            emitToast("Branch name is required.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(workspace = it.workspace.copy(isCreatingBranch = true, migrationError = null)) }
            repo.createBranch(
                businessId = biz.businessId,
                ownerUid = biz.ownerUid,
                memberUids = biz.memberUids,
                name = name,
                code = code,
                address = address,
                phone = phone,
                bankInfo = biz.bankInfo,
            ).onSuccess { newBranch ->
                _uiState.update { cur ->
                    cur.copy(
                        workspace = cur.workspace.copy(
                            isCreatingBranch = false,
                            branches = cur.workspace.branches + newBranch,
                        )
                    )
                }
                emitToast("Branch \"${newBranch.name}\" created!")
            }.onFailure { err ->
                val msg = friendlyFirestoreError(err)
                _uiState.update {
                    it.copy(workspace = it.workspace.copy(isCreatingBranch = false, migrationError = msg))
                }
                emitToast("Failed to create branch: $msg")
            }
        }
    }

    // =========================================================
    // PHASE 3: STAFF ROLES, INVITE CODES & ACCESS SYNC
    // =========================================================
    fun isBizOwnerRole(): Boolean {
        val ws = _uiState.value.workspace
        return ws.mode != WorkspaceMode.BUSINESS || ws.activeRole == BusinessRole.OWNER
    }

    fun canManageCatalog(): Boolean {
        val ws = _uiState.value.workspace
        return ws.mode != WorkspaceMode.BUSINESS ||
            ws.activeRole == BusinessRole.OWNER ||
            ws.activeRole == BusinessRole.MANAGER
    }

    fun canWriteOps(): Boolean {
        val ws = _uiState.value.workspace
        return ws.mode != WorkspaceMode.BUSINESS ||
            ws.activeRole == BusinessRole.OWNER ||
            ws.activeRole == BusinessRole.MANAGER ||
            ws.activeRole == BusinessRole.CASHIER
    }

    fun isAuditorReadOnly(): Boolean {
        val ws = _uiState.value.workspace
        return ws.mode == WorkspaceMode.BUSINESS && ws.activeRole == BusinessRole.AUDITOR
    }

    fun openStaffManagement() {
        val ws = _uiState.value.workspace
        if (ws.business == null) {
            emitToast("Migrate to Business Mode first to invite staff.")
            return
        }
        _uiState.update {
            it.copy(
                activeModal = ActiveModal.StaffManagement,
                workspace = it.workspace.copy(staffError = null, lastCreatedInvite = null),
            )
        }
        refreshStaffAndInvites()
    }

    fun openJoinBusiness() {
        _uiState.update {
            it.copy(
                activeModal = ActiveModal.JoinBusiness,
                workspace = it.workspace.copy(staffError = null),
            )
        }
    }

    fun clearStaffError() {
        _uiState.update { it.copy(workspace = it.workspace.copy(staffError = null)) }
    }

    fun refreshStaffAndInvites() {
        val bRepo = businessRepo ?: return
        val sRepo = staffRepo ?: return
        val ws = _uiState.value.workspace
        val biz = ws.business ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(workspace = it.workspace.copy(isManagingStaff = true, staffError = null)) }
            val ctxRes = bRepo.discoverBusinessContext(currentUserId, biz.businessId)
            val invRes = sRepo.fetchInvites(biz.businessId, currentUserId)
            val ctx = ctxRes.getOrNull()
            val invites = invRes.getOrNull()
            val errMsg = ctxRes.exceptionOrNull()?.let { friendlyFirestoreError(it) }
                ?: invRes.exceptionOrNull()?.let { friendlyFirestoreError(it) }
            _uiState.update { cur ->
                val curWs = cur.workspace
                cur.copy(
                    workspace = curWs.copy(
                        isManagingStaff = false,
                        business = ctx?.business ?: curWs.business,
                        branches = ctx?.branches ?: curWs.branches,
                        members = ctx?.members ?: curWs.members,
                        invites = invites ?: curWs.invites,
                        activeRole = ctx?.let { BusinessRole.fromRaw(it.member.role) } ?: curWs.activeRole,
                        staffError = errMsg,
                    )
                )
            }
        }
    }

    fun createStaffInvite(
        displayName: String,
        role: BusinessRole,
        allBranches: Boolean,
        branchIds: List<String>,
    ) {
        val sRepo = staffRepo ?: return
        val ws = _uiState.value.workspace
        val biz = ws.business ?: return
        if (ws.activeRole != BusinessRole.OWNER) {
            emitToast("Only the business Owner can create staff invite codes.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(workspace = it.workspace.copy(isManagingStaff = true, staffError = null)) }
            sRepo.createInvite(
                businessId = biz.businessId,
                memberUids = biz.memberUids,
                displayName = displayName,
                role = role,
                allBranches = allBranches,
                branchIds = branchIds,
            ).onSuccess { invite ->
                _uiState.update { cur ->
                    cur.copy(
                        workspace = cur.workspace.copy(
                            isManagingStaff = false,
                            lastCreatedInvite = invite,
                            invites = listOf(invite) + cur.workspace.invites.filterNot { it.inviteCode == invite.inviteCode },
                        )
                    )
                }
                emitToast("Invite code ${invite.inviteCode} created!")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: friendlyFirestoreError(err)
                _uiState.update { it.copy(workspace = it.workspace.copy(isManagingStaff = false, staffError = msg)) }
                emitToast(msg)
            }
        }
    }

    fun revokeStaffInvite(inviteCode: String) {
        val sRepo = staffRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(workspace = it.workspace.copy(isManagingStaff = true, staffError = null)) }
            sRepo.revokeInvite(inviteCode)
                .onSuccess {
                    _uiState.update { cur ->
                        cur.copy(
                            workspace = cur.workspace.copy(
                                isManagingStaff = false,
                                invites = cur.workspace.invites.map {
                                    if (it.inviteCode == inviteCode) it.copy(status = "REVOKED") else it
                                },
                                lastCreatedInvite = cur.workspace.lastCreatedInvite?.takeUnless { it.inviteCode == inviteCode },
                            )
                        )
                    }
                    emitToast("Invite code revoked")
                }
                .onFailure { err ->
                    val msg = friendlyFirestoreError(err)
                    _uiState.update { it.copy(workspace = it.workspace.copy(isManagingStaff = false, staffError = msg)) }
                    emitToast(msg)
                }
        }
    }

    fun claimStaffInvite(inviteCode: String, displayName: String) {
        val sRepo = staffRepo ?: return
        val bRepo = businessRepo ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(workspace = it.workspace.copy(isManagingStaff = true, staffError = null)) }
            sRepo.claimInvite(inviteCode, displayName)
                .onSuccess { claimed ->
                    val ctx = bRepo.discoverBusinessContext(currentUserId, claimed.businessId).getOrNull()
                    if (ctx != null && ctx.branches.isNotEmpty()) {
                        val targetBranch = ctx.branches.firstOrNull {
                            it.branchId in claimed.branchIds
                        }?.branchId ?: ctx.branches.first().branchId
                        workspacePrefs?.save(currentUserId, WorkspaceMode.BUSINESS, ctx.business.businessId, targetBranch)
                        _uiState.update { cur ->
                            cur.copy(
                                activeModal = null,
                                cart = emptyList(),
                                workspace = cur.workspace.copy(
                                    mode = WorkspaceMode.BUSINESS,
                                    business = ctx.business,
                                    branches = ctx.branches,
                                    members = ctx.members,
                                    activeBranchId = targetBranch,
                                    activeRole = BusinessRole.fromRaw(ctx.member.role),
                                    isManagingStaff = false,
                                    staffError = null,
                                ),
                            )
                        }
                        attachBusinessObserver(ctx.business.businessId, targetBranch)
                        emitToast("Joined ${ctx.business.name} as ${claimed.role.name}!")
                    } else {
                        _uiState.update {
                            it.copy(
                                activeModal = null,
                                workspace = it.workspace.copy(isManagingStaff = false, staffError = null),
                            )
                        }
                        emitToast("Invite claimed! Ask the owner to tap Sync Branch Access so your branch records appear.")
                    }
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: friendlyFirestoreError(err)
                    _uiState.update { it.copy(workspace = it.workspace.copy(isManagingStaff = false, staffError = msg)) }
                    emitToast(msg)
                }
        }
    }

    fun updateStaffMember(
        memberUid: String,
        role: BusinessRole,
        displayName: String,
        allBranches: Boolean,
        branchIds: List<String>,
        active: Boolean,
    ) {
        val sRepo = staffRepo ?: return
        val ws = _uiState.value.workspace
        val biz = ws.business ?: return
        if (ws.activeRole != BusinessRole.OWNER) {
            emitToast("Only the business Owner can update staff roles.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(workspace = it.workspace.copy(isManagingStaff = true, staffError = null)) }
            sRepo.updateMemberAccess(
                businessId = biz.businessId,
                ownerUid = biz.ownerUid,
                memberUid = memberUid,
                role = role,
                displayName = displayName,
                allBranches = allBranches,
                branchIds = branchIds,
                active = active,
            ).onSuccess {
                val synced = sRepo.syncBusinessMemberUids(biz.businessId, biz.ownerUid)
                refreshStaffAndInvites()
                if (synced.isSuccess) {
                    emitToast("Staff access updated & synced!")
                } else {
                    emitToast("Role updated. Tap Sync Branch Access to finish syncing records.")
                }
            }.onFailure { err ->
                val msg = err.localizedMessage ?: friendlyFirestoreError(err)
                _uiState.update { it.copy(workspace = it.workspace.copy(isManagingStaff = false, staffError = msg)) }
                emitToast(msg)
            }
        }
    }

    fun syncStaffAccess() {
        val sRepo = staffRepo ?: return
        val ws = _uiState.value.workspace
        val biz = ws.business ?: return
        if (ws.activeRole != BusinessRole.OWNER) {
            emitToast("Only the business Owner can sync branch access.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(workspace = it.workspace.copy(isManagingStaff = true, staffError = null)) }
            sRepo.syncBusinessMemberUids(biz.businessId, biz.ownerUid)
                .onSuccess { count ->
                    refreshStaffAndInvites()
                    emitToast("Access synced across $count record(s)!")
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: friendlyFirestoreError(err)
                    _uiState.update { it.copy(workspace = it.workspace.copy(isManagingStaff = false, staffError = msg)) }
                    emitToast(msg)
                }
        }
    }

    // =========================================================
    // PHASE 4: WHATSAPP BUSINESS ASSISTANT PAIRING
    // =========================================================
    fun openWhatsappAssistant() {
        if (_uiState.value.workspace.business == null) {
            emitToast("Migrate to Business Mode first to link WhatsApp.")
            return
        }
        _uiState.update {
            it.copy(
                activeModal = ActiveModal.WhatsAppAssistant,
                workspace = it.workspace.copy(whatsappError = null, lastCreatedWhatsappPairing = null),
            )
        }
        refreshWhatsappLinks()
    }

    fun clearWhatsappError() {
        _uiState.update { it.copy(workspace = it.workspace.copy(whatsappError = null)) }
    }

    fun refreshWhatsappLinks() {
        val repo = whatsappRepo ?: return
        val biz = _uiState.value.workspace.business ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(workspace = it.workspace.copy(isManagingWhatsapp = true, whatsappError = null)) }
            repo.fetchLinks(biz.businessId, currentUserId)
                .onSuccess { links ->
                    _uiState.update {
                        it.copy(
                            workspace = it.workspace.copy(
                                isManagingWhatsapp = false,
                                whatsappLinks = links,
                                whatsappError = null,
                            )
                        )
                    }
                }
                .onFailure { err ->
                    val msg = friendlyFirestoreError(err)
                    _uiState.update {
                        it.copy(workspace = it.workspace.copy(isManagingWhatsapp = false, whatsappError = msg))
                    }
                }
        }
    }

    fun createWhatsappPairing(displayLabel: String, branchId: String, role: BusinessRole) {
        val repo = whatsappRepo ?: return
        val ws = _uiState.value.workspace
        val biz = ws.business ?: return
        if (!canManageCatalog()) {
            emitToast("Only Owners and Managers can pair WhatsApp lines.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(workspace = it.workspace.copy(isManagingWhatsapp = true, whatsappError = null)) }
            repo.createPendingLink(
                businessId = biz.businessId,
                branchId = branchId,
                memberUids = biz.memberUids,
                displayLabel = displayLabel,
                role = role,
            ).onSuccess { pairing ->
                _uiState.update { cur ->
                    cur.copy(
                        workspace = cur.workspace.copy(
                            isManagingWhatsapp = false,
                            lastCreatedWhatsappPairing = pairing,
                            whatsappLinks = listOf(pairing.link) + cur.workspace.whatsappLinks,
                        )
                    )
                }
                emitToast("Pairing code ready: PAIR ${pairing.pairingCode}")
            }.onFailure { err ->
                val msg = err.localizedMessage ?: friendlyFirestoreError(err)
                _uiState.update { it.copy(workspace = it.workspace.copy(isManagingWhatsapp = false, whatsappError = msg)) }
                emitToast(msg)
            }
        }
    }

    fun revokeWhatsappLink(linkId: String) {
        val repo = whatsappRepo ?: return
        val biz = _uiState.value.workspace.business ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(workspace = it.workspace.copy(isManagingWhatsapp = true, whatsappError = null)) }
            repo.revokeLink(biz.businessId, linkId)
                .onSuccess {
                    _uiState.update { cur ->
                        cur.copy(
                            workspace = cur.workspace.copy(
                                isManagingWhatsapp = false,
                                whatsappLinks = cur.workspace.whatsappLinks.map {
                                    if (it.linkId == linkId) it.copy(pairingStatus = "REVOKED") else it
                                },
                                lastCreatedWhatsappPairing = cur.workspace.lastCreatedWhatsappPairing
                                    ?.takeUnless { it.link.linkId == linkId },
                            )
                        )
                    }
                    emitToast("WhatsApp line disconnected")
                }
                .onFailure { err ->
                    val msg = friendlyFirestoreError(err)
                    _uiState.update { it.copy(workspace = it.workspace.copy(isManagingWhatsapp = false, whatsappError = msg)) }
                    emitToast(msg)
                }
        }
    }

    fun deleteWhatsappLink(linkId: String) {
        val repo = whatsappRepo ?: return
        val biz = _uiState.value.workspace.business ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(workspace = it.workspace.copy(isManagingWhatsapp = true, whatsappError = null)) }
            repo.deleteLink(biz.businessId, linkId)
                .onSuccess {
                    _uiState.update { cur ->
                        cur.copy(
                            workspace = cur.workspace.copy(
                                isManagingWhatsapp = false,
                                whatsappLinks = cur.workspace.whatsappLinks.filterNot { it.linkId == linkId },
                            )
                        )
                    }
                    emitToast("Removed revoked link")
                }
                .onFailure { err ->
                    val msg = friendlyFirestoreError(err)
                    _uiState.update { it.copy(workspace = it.workspace.copy(isManagingWhatsapp = false, whatsappError = msg)) }
                    emitToast(msg)
                }
        }
    }

    private fun friendlyFirestoreError(error: Throwable): String {
        val fsEx = error as? FirebaseFirestoreException
        return when (fsEx?.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "Cloud access denied. Please sign in again with your shop Google account."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Unable to reach cloud sync. Check your internet connection."
            else -> error.localizedMessage ?: "Cloud sync error. Please try again."
        }
    }

    fun clearSyncError() {
        _uiState.update {
            it.copy(
                syncError = null,
                syncStatus = if (pendingSyncCount.get() > 0) SyncStatus.SYNCING else SyncStatus.SYNCED,
            )
        }
    }

    private fun commit(transform: (AppState) -> AppState) {
        var prevState: AppState? = null
        var nextState: AppState? = null
        _uiState.update { current ->
            prevState = current.appState
            val updated = transform(current.appState)
            nextState = updated
            val snap = InventoryAlertEngine.compute(updated, current.alertSettings.slowMovingDays)
            current.copy(appState = updated, alertsSnapshot = snap, syncStatus = SyncStatus.SYNCING)
        }
        _events.tryEmit(UiEvent.EvaluateAlerts(force = false))
        val oldSnap = prevState ?: return
        val newSnap = nextState ?: return
        if (oldSnap == newSnap) {
            if (pendingSyncCount.get() == 0 && _uiState.value.syncError == null) {
                _uiState.update { it.copy(syncStatus = SyncStatus.SYNCED) }
            }
            return
        }
        pendingSyncCount.incrementAndGet()
        viewModelScope.launch {
            try {
                syncMutex.withLock {
                    val ws = _uiState.value.workspace
                    val biz = ws.business
                    val syncResult = if (ws.mode == WorkspaceMode.BUSINESS && biz != null && businessRepo != null) {
                        businessRepo.syncBranchDelta(
                            businessId = biz.businessId,
                            branchId = ws.activeBranchId,
                            uid = currentUserId,
                            memberUids = biz.memberUids,
                            role = ws.activeRole,
                            oldState = oldSnap,
                            newState = newSnap,
                        )
                    } else {
                        repository.syncDelta(currentUserId, oldSnap, newSnap)
                    }
                    syncResult
                        .onSuccess {
                            val timeNow = FormatUtils.nowStr().takeLast(5)
                            _uiState.update {
                                it.copy(
                                    lastSyncedAt = timeNow,
                                    syncError = null,
                                )
                            }
                        }
                        .onFailure { err ->
                            val msg = friendlyFirestoreError(err)
                            _uiState.update {
                                it.copy(
                                    syncStatus = SyncStatus.OFFLINE,
                                    syncError = msg,
                                )
                            }
                            emitToast("Sync failed: $msg")
                        }
                }
            } finally {
                val remaining = pendingSyncCount.decrementAndGet()
                if (remaining == 0 && _uiState.value.syncError == null) {
                    _uiState.update { it.copy(syncStatus = SyncStatus.SYNCED) }
                }
            }
        }
    }

    private fun replaceAll(nextState: AppState, successMessage: String) {
        if (_uiState.value.workspace.mode == WorkspaceMode.BUSINESS) {
            emitToast("Protected in Business Mode: audit logs cannot be wiped. Switch to Legacy Mode to restore a v1 JSON backup.")
            return
        }
        _uiState.update { it.copy(appState = nextState, activeModal = null, syncStatus = SyncStatus.SYNCING) }
        pendingSyncCount.incrementAndGet()
        viewModelScope.launch {
            try {
                syncMutex.withLock {
                    repository.replaceAllData(currentUserId, nextState)
                        .onSuccess {
                            val timeNow = FormatUtils.nowStr().takeLast(5)
                            _uiState.update { it.copy(lastSyncedAt = timeNow, syncError = null) }
                            emitToast(successMessage)
                        }
                        .onFailure { err ->
                            val msg = friendlyFirestoreError(err)
                            _uiState.update { it.copy(syncStatus = SyncStatus.OFFLINE, syncError = msg) }
                            emitToast("Sync failed: $msg")
                        }
                }
            } finally {
                val remaining = pendingSyncCount.decrementAndGet()
                if (remaining == 0 && _uiState.value.syncError == null) {
                    _uiState.update { it.copy(syncStatus = SyncStatus.SYNCED) }
                }
            }
        }
    }

    private fun allocId(state: AppState): Pair<Int, AppState> {
        val id = state.nextId.coerceAtLeast(1)
        return id to state.copy(nextId = id + 1)
    }

    private fun emitToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
        _events.tryEmit(UiEvent.Toast(msg))
    }

    fun showToast(msg: String) {
        emitToast(msg)
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun requireOwner(action: String, onAllowed: () -> Unit) {
        if (!_uiState.value.appState.sellerMode) {
            onAllowed()
        } else {
            _uiState.update {
                it.copy(activeModal = ActiveModal.PinPrompt(action, onAllowed))
            }
        }
    }

    fun verifyPinAndProceed(pinInput: String, onSuccess: () -> Unit): Boolean {
        val correctPin = _uiState.value.appState.pin
        return if (pinInput == correctPin) {
            _uiState.update { it.copy(activeModal = null) }
            onSuccess()
            true
        } else {
            emitToast("Wrong PIN")
            false
        }
    }

    fun dismissModal() {
        _uiState.update { it.copy(activeModal = null) }
    }

    fun openModal(modal: ActiveModal) {
        _uiState.update { it.copy(activeModal = modal) }
    }

    // Navigation
    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(currentTab = tab) }
    }

    fun selectCountSubTab(sub: CountSubTab) {
        _uiState.update { it.copy(countSubTab = sub) }
    }

    fun selectCashSubTab(sub: CashSubTab) {
        _uiState.update { it.copy(cashSubTab = sub) }
    }

    // Top bar actions
    fun cycleLang() {
        val next = AppLang.fromCode(_uiState.value.appState.lang).next()
        commit { it.copy(lang = next.code) }
        emitToast("Language: ${next.pillCode}")
    }

    fun toggleOwnerSellerMode() {
        if (_uiState.value.appState.sellerMode) {
            _uiState.update {
                it.copy(
                    activeModal = ActiveModal.PinPrompt("unlock Owner Mode") {
                        commit { s -> s.copy(sellerMode = false) }
                        emitToast("Owner Mode unlocked")
                    }
                )
            }
        } else {
            commit { it.copy(sellerMode = true) }
            emitToast("Seller Mode active")
        }
    }

    fun requestOpenSettings() {
        requireOwner("open settings") {
            _uiState.update { it.copy(activeModal = ActiveModal.Settings) }
        }
    }

    // Demo Store Seeder (exact match with HTML spec)
    fun requestSeedDemo() {
        if (_uiState.value.appState.skus.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    activeModal = ActiveModal.ConfirmAction(
                        title = "Load Demo Products?",
                        message = "Add any missing Nigerian demo products (Peak Milk, Indomie, Malta Guinness, Oraimo PowerBank)?",
                        confirmLabel = "Add Demo Items",
                        onConfirm = { performSeedDemo() },
                    )
                )
            }
        } else {
            performSeedDemo()
        }
    }

    private fun performSeedDemo() {
        commit { st0 ->
            var st = st0
            val ts = FormatUtils.nowStr()
            val demoItems = listOf(
                SkuItem(
                    skuCode = "GRO-001", barcode = "6151100001", name = "Peak Milk 170g",
                    category = "Provisions", shelf = "Aisle 1", unit = "tin", bulkUnit = "carton",
                    packSize = 24, costPrice = 620.0, sellingPrice = 750.0, wholesalePrice = 710.0,
                    vipPrice = 700.0, minPrice = 690.0, bulkPrice = 17000.0, reorderLevel = 12,
                    expiryDate = "2027-06-30", taxable = false, hasEmpty = false,
                    trackSerial = false, serials = emptyList(), currentQty = 38,
                ),
                SkuItem(
                    skuCode = "GRO-002", barcode = "6151100002", name = "Indomie Onion 70g",
                    category = "Noodles", shelf = "Aisle 2", unit = "pack", bulkUnit = "carton",
                    packSize = 40, costPrice = 220.0, sellingPrice = 280.0, wholesalePrice = 260.0,
                    vipPrice = 255.0, minPrice = 250.0, bulkPrice = 10400.0, reorderLevel = 20,
                    expiryDate = "2027-03-15", taxable = false, hasEmpty = false,
                    trackSerial = false, serials = emptyList(), currentQty = 95,
                ),
                SkuItem(
                    skuCode = "BEV-001", barcode = "6151100004", name = "Malta Guinness 33cl",
                    category = "Drinks", shelf = "Fridge", unit = "bottle", bulkUnit = "crate",
                    packSize = 24, costPrice = 430.0, sellingPrice = 550.0, wholesalePrice = 500.0,
                    vipPrice = 490.0, minPrice = 480.0, bulkPrice = 11800.0, reorderLevel = 15,
                    expiryDate = "2027-05-01", taxable = true, hasEmpty = true,
                    trackSerial = false, serials = emptyList(), currentQty = 10,
                ),
                SkuItem(
                    skuCode = "GAD-001", barcode = "6151100009", name = "Oraimo 20,000mAh PowerBank",
                    category = "Gadgets", shelf = "Glass Case", unit = "pcs", bulkUnit = "carton",
                    packSize = 1, costPrice = 18000.0, sellingPrice = 24500.0, wholesalePrice = 23000.0,
                    vipPrice = 22500.0, minPrice = 22000.0, bulkPrice = 0.0, reorderLevel = 2,
                    expiryDate = "", taxable = true, hasEmpty = false,
                    trackSerial = true, serials = listOf("ORA-880101", "ORA-880102", "ORA-880103"),
                    currentQty = 3,
                ),
            )

            val skus = st.skus.toMutableList()
            val ledger = st.ledger.toMutableList()
            for (d in demoItems) {
                if (skus.any { it.skuCode == d.skuCode }) continue
                val (newId, s1) = allocId(st); st = s1
                val sku = d.copy(id = newId)
                skus.add(sku)
                val (ledId, s2) = allocId(st); st = s2
                ledger.add(
                    LedgerEntry(
                        id = ledId, skuId = sku.id, skuCode = sku.skuCode, skuName = sku.name,
                        movementType = "OPENING", qtyBefore = 0, qtyChange = sku.currentQty,
                        qtyAfter = sku.currentQty, unitCost = sku.costPrice,
                        ref = "OPEN-${sku.skuCode}", reason = "Demo stock", createdAt = ts,
                    )
                )
            }

            val customers = st.customers.toMutableList()
            if (customers.isEmpty()) {
                val (c1, s1) = allocId(st); st = s1
                customers.add(
                    Customer(
                        id = c1, name = "Mama Chinedu", phone = "08031234567",
                        totalBought = 18500.0, totalPaid = 12000.0, balance = 6500.0,
                        wallet = 0.0, emptiesOwed = 2, layawayNote = "",
                    )
                )
                val (c2, s2) = allocId(st); st = s2
                customers.add(
                    Customer(
                        id = c2, name = "Alhaji Musa", phone = "08055512345",
                        totalBought = 0.0, totalPaid = 0.0, balance = 0.0,
                        wallet = 15000.0, emptiesOwed = 0, layawayNote = "Oraimo PowerBank",
                    )
                )
            }

            val suppliers = st.suppliers.toMutableList()
            if (suppliers.isEmpty()) {
                val (spId, s1) = allocId(st); st = s1
                suppliers.add(Supplier(id = spId, name = "Wuse Distributors", phone = "08025551122", balance = 15000.0))
            }

            val bank = st.bankInfo.ifBlank { "Moniepoint • 8012345678 • StockPulse Store" }
            st.copy(skus = skus, ledger = ledger, customers = customers, suppliers = suppliers, bankInfo = bank)
        }
        dismissModal()
        emitToast("Demo store loaded!")
    }

    // SELL / POS
    fun setPriceTier(tier: PriceTier) {
        _uiState.update { it.copy(priceTier = tier) }
    }

    fun setPosSearch(query: String) {
        _uiState.update { it.copy(posSearch = query) }
    }

    fun setPosCategory(cat: String) {
        _uiState.update { it.copy(posCategory = cat) }
    }

    fun tierUnitPrice(sku: SkuItem, tier: PriceTier = _uiState.value.priceTier): Double = when (tier) {
        PriceTier.WHOLESALE -> if (sku.wholesalePrice > 0) sku.wholesalePrice else sku.sellingPrice
        PriceTier.VIP -> if (sku.vipPrice > 0) sku.vipPrice else sku.sellingPrice
        PriceTier.RETAIL -> sku.sellingPrice
    }

    fun activeVatRate(): Double {
        val st = _uiState.value.appState
        return if (st.enableVat) max(0.0, st.vatRate) / 100.0 else 0.0
    }

    fun usedInCart(skuId: Int, cart: List<CartLine> = _uiState.value.cart): Int =
        cart.filter { it.skuId == skuId }.sumOf { it.qty * it.multiplier }

    private fun normalizeBarcode(raw: String): String {
        val stripped = raw.trim().replace(Regex("[\\s-]"), "").lowercase()
        return if (stripped.isNotEmpty() && stripped.all { it.isDigit() }) {
            stripped.trimStart('0').ifEmpty { "0" }
        } else {
            stripped
        }
    }

    private fun findSkuByCode(code: String): SkuItem? {
        val raw = code.trim().lowercase()
        val norm = normalizeBarcode(code)
        if (raw.isEmpty()) return null
        return _uiState.value.appState.skus.firstOrNull {
            it.skuCode.trim().lowercase() == raw ||
                it.barcode.trim().lowercase() == raw ||
                (norm.isNotEmpty() && (normalizeBarcode(it.barcode) == norm || normalizeBarcode(it.skuCode) == norm))
        }
    }

    fun addBySearchOrBarcode(code: String) {
        val q = code.trim()
        if (q.isEmpty()) return
        val match = findSkuByCode(q)
        if (match != null) {
            if (addToCart(match.id, "UNIT", 1)) {
                emitToast("Added ${match.name}")
                _uiState.update { it.copy(posSearch = "") }
            }
        } else {
            emitToast("Unknown barcode/SKU: $q")
        }
    }

    fun onBarcodeScannedForSell(code: String) {
        val cleaned = code.trim()
        if (cleaned.isEmpty()) return
        val match = findSkuByCode(cleaned)
        if (match != null) {
            if (addToCart(match.id, "UNIT", 1)) {
                emitToast("Added ${match.name} to checkout (${match.currentQty} ${match.unit} left)")
                _uiState.update { it.copy(posSearch = "") }
            }
        } else if (!_uiState.value.appState.sellerMode) {
            emitToast("Barcode not found: $cleaned")
            _uiState.update {
                it.copy(
                    activeModal = ActiveModal.ConfirmAction(
                        title = "Barcode Not Found",
                        message = "No product matches barcode \"$cleaned\" yet. Save this barcode on an existing product under Stock, or tap Add Product to create a new item.",
                        confirmLabel = "Add Product",
                        onConfirm = {
                            _uiState.update { cur ->
                                cur.copy(activeModal = ActiveModal.SkuForm(prefillBarcode = cleaned))
                            }
                        },
                    )
                )
            }
        } else {
            emitToast("Barcode not found: $cleaned")
        }
    }

    fun addToCart(skuId: Int, mode: String = "UNIT", qtyAdd: Int = 1): Boolean {
        val ui = _uiState.value
        val sku = ui.appState.skus.firstOrNull { it.id == skuId } ?: return false
        if (sku.currentQty <= 0) {
            emitToast("SOLD OUT! Restock under Stock tab.")
            return false
        }
        val mult = if (mode == "BULK") sku.packSize.coerceAtLeast(1) else 1
        if (usedInCart(skuId, ui.cart) + (mult * qtyAdd) > sku.currentQty) {
            emitToast("Only ${sku.currentQty} ${sku.unit} left on shelf!")
            return false
        }
        val uP = tierUnitPrice(sku, ui.priceTier)
        val price = if (mode == "BULK") {
            if (sku.bulkPrice > 0) sku.bulkPrice else uP * mult
        } else uP
        val minP = sku.minPrice * mult
        val label = if (mode == "BULK") sku.bulkUnit.ifBlank { "carton" } else sku.unit

        _uiState.update { current ->
            val nextCart = current.cart.toMutableList()
            if (sku.trackSerial && mode == "UNIT") {
                repeat(qtyAdd) { idx ->
                    val serial = sku.serials.getOrNull(idx).orEmpty()
                    nextCart.add(
                        CartLine(
                            skuId = sku.id, skuCode = sku.skuCode, name = sku.name,
                            mode = mode, unitLabel = label, multiplier = 1, qty = 1,
                            unitPrice = price, basePrice = price, minPrice = minP,
                            baseCost = sku.costPrice, taxable = sku.taxable,
                            hasEmpty = sku.hasEmpty, trackSerial = true, serial = serial,
                        )
                    )
                }
            } else {
                val exIdx = nextCart.indexOfFirst { it.skuId == skuId && it.mode == mode }
                if (exIdx >= 0) {
                    val ex = nextCart[exIdx]
                    nextCart[exIdx] = ex.copy(qty = ex.qty + qtyAdd)
                } else {
                    nextCart.add(
                        CartLine(
                            skuId = sku.id, skuCode = sku.skuCode, name = sku.name,
                            mode = mode, unitLabel = label, multiplier = mult, qty = qtyAdd,
                            unitPrice = price, basePrice = price, minPrice = minP,
                            baseCost = sku.costPrice, taxable = sku.taxable,
                            hasEmpty = sku.hasEmpty, trackSerial = false, serial = "",
                        )
                    )
                }
            }
            current.copy(cart = nextCart)
        }
        return true
    }

    fun setListeningVoice(listening: Boolean) {
        _uiState.update { it.copy(isListeningVoice = listening) }
    }

    fun processVoiceText(raw: String) {
        val skus = _uiState.value.appState.skus
        if (skus.isEmpty()) {
            emitToast("Add products or Demo first")
            return
        }
        val parsed = VoiceParser.parse(raw, skus)
        val addedMsgs = mutableListOf<String>()
        for (item in parsed.items) {
            if (addToCart(item.sku.id, item.mode, item.qty)) {
                val label = if (item.mode == "BULK") item.sku.bulkUnit.ifBlank { "ctn" } else item.sku.unit
                addedMsgs.add("${item.qty} $label ${item.sku.name}")
            }
        }
        _uiState.update {
            it.copy(
                voiceFeedback = VoiceFeedback(
                    heard = raw,
                    addedItems = addedMsgs,
                    detectedPayment = parsed.detectedPayment,
                )
            )
        }
        if (parsed.detectedPayment != null && _uiState.value.cart.isNotEmpty()) {
            openCheckout(preselectedMethod = parsed.detectedPayment)
        }
    }

    fun dismissVoiceFeedback() {
        _uiState.update { it.copy(voiceFeedback = null) }
    }

    fun cartTotals(): Triple<Double, Double, Double> {
        val vr = activeVatRate()
        var sub = 0.0
        var vat = 0.0
        for (c in _uiState.value.cart) {
            val amt = c.qty * c.unitPrice
            sub += amt
            if (vr > 0 && c.taxable) vat += amt * vr
        }
        return Triple(sub, vat, sub + vat)
    }

    fun openCheckout(preselectedMethod: PaymentMethod? = null) {
        if (_uiState.value.cart.isEmpty()) {
            emitToast("Tap any product first to add it to checkout!")
            return
        }
        val st = _uiState.value.appState
        val defaultCashier = st.activeCashier.ifBlank {
            if (st.sellerMode) st.staffNames.firstOrNull().orEmpty() else "Owner"
        }
        _uiState.update {
            it.copy(
                checkoutDraft = CheckoutDraft(
                    method = preselectedMethod ?: PaymentMethod.CASH,
                    emptyAction = "RETURNED",
                    splitCash = "0",
                    splitBank = "0",
                    selectedCustomerId = 0,
                    newCustomerName = "",
                    newCustomerPhone = "",
                    walkInNote = "",
                    cashierName = defaultCashier,
                ),
                activeModal = ActiveModal.Checkout,
            )
        }
    }

    fun updateCheckoutDraft(transform: (CheckoutDraft) -> CheckoutDraft) {
        _uiState.update { it.copy(checkoutDraft = transform(it.checkoutDraft)) }
    }

    fun cartStep(index: Int, delta: Int) {
        val current = _uiState.value
        val line = current.cart.getOrNull(index) ?: return
        val sku = current.appState.skus.firstOrNull { it.id == line.skuId } ?: return
        val nextQty = line.qty + delta
        if (delta > 0 && usedInCart(line.skuId, current.cart) + line.multiplier > sku.currentQty) {
            emitToast("Max stock reached")
            return
        }
        _uiState.update { st ->
            val nextCart = st.cart.toMutableList()
            if (nextQty <= 0) nextCart.removeAt(index)
            else nextCart[index] = nextCart[index].copy(qty = nextQty)
            st.copy(
                cart = nextCart,
                activeModal = if (nextCart.isEmpty() && st.activeModal is ActiveModal.Checkout) null else st.activeModal,
            )
        }
    }

    fun updateCartSerial(index: Int, serial: String) {
        _uiState.update { st ->
            val nextCart = st.cart.toMutableList()
            if (index in nextCart.indices) {
                nextCart[index] = nextCart[index].copy(serial = serial)
            }
            st.copy(cart = nextCart)
        }
    }

    fun editCartPrice(index: Int, newPriceRaw: String) {
        val line = _uiState.value.cart.getOrNull(index) ?: return
        val np = max(0.0, newPriceRaw.toDoubleOrNull() ?: 0.0)
        val applyOverride = {
            _uiState.update { st ->
                val nextCart = st.cart.toMutableList()
                if (index in nextCart.indices) {
                    nextCart[index] = nextCart[index].copy(unitPrice = np)
                }
                st.copy(cart = nextCart)
            }
            if (np != line.basePrice) {
                val cur = _uiState.value.appState.currency
                commit { st0 ->
                    val (ledId, s1) = allocId(st0)
                    s1.copy(
                        ledger = s1.ledger + LedgerEntry(
                            id = ledId, skuId = line.skuId, skuCode = line.skuCode, skuName = line.name,
                            movementType = "PRICE_OVERRIDE", amount = np - line.basePrice,
                            ref = "HAGGLE",
                            reason = "Price ${FormatUtils.money(line.basePrice, cur)} -> ${FormatUtils.money(np, cur)}",
                            createdAt = FormatUtils.nowStr(),
                        )
                    )
                }
            }
        }
        if (line.minPrice > 0 && np < line.minPrice && _uiState.value.appState.sellerMode) {
            val minLabel = FormatUtils.money(line.minPrice, _uiState.value.appState.currency)
            _uiState.update {
                it.copy(
                    activeModal = ActiveModal.PinPrompt(
                        actionDescription = "sell below Last Price ($minLabel)",
                        onSuccess = {
                            applyOverride()
                            _uiState.update { s -> s.copy(activeModal = ActiveModal.Checkout) }
                        }
                    )
                )
            }
        } else {
            applyOverride()
        }
    }

    fun clearCart() {
        _uiState.update { it.copy(cart = emptyList(), activeModal = null) }
    }

    fun completeSale() {
        if (!canWriteOps()) {
            emitToast("Read-only Auditor access cannot record sales.")
            return
        }
        val ui = _uiState.value
        val cart = ui.cart
        if (cart.isEmpty()) return
        val draft = ui.checkoutDraft
        val (sub, vat, total) = cartTotals()
        val costTotal = cart.sumOf { it.qty * it.multiplier * it.baseCost }
        val ref = "INV-${(ui.appState.sales.size + 1).toString().padStart(4, '0')}"
        val hasEmpty = cart.any { it.hasEmpty }
        val empOwes = hasEmpty && draft.emptyAction == "OWES"
        val spCash = max(0.0, draft.splitCash.toDoubleOrNull() ?: 0.0)
        val spBank = max(0.0, draft.splitBank.toDoubleOrNull() ?: 0.0)
        val spCredit = max(0.0, total - spCash - spBank)

        val needsCustomer = draft.method == PaymentMethod.CREDIT ||
            draft.method == PaymentMethod.WALLET ||
            empOwes ||
            (draft.method == PaymentMethod.SPLIT && spCredit > 0.0)

        if (needsCustomer && draft.selectedCustomerId == 0 && draft.newCustomerName.trim().isEmpty()) {
            emitToast("Please select or enter a Customer.")
            return
        }

        val custPreviewName = if (draft.selectedCustomerId != 0) {
            ui.appState.customers.firstOrNull { it.id == draft.selectedCustomerId }?.name
                ?: draft.walkInNote.ifBlank { "Walk-in Customer" }
        } else {
            draft.newCustomerName.trim().ifBlank { draft.walkInNote.trim().ifBlank { "Walk-in Customer" } }
        }

        if (draft.method == PaymentMethod.POS_PUSH) {
            viewModelScope.launch {
                updateCheckoutDraft { it.copy(isPushingPos = true) }
                val res = AndroidHelpers.pushToCounterPos(
                    bridgeUrl = ui.appState.bridgeUrl,
                    ref = ref,
                    amount = total,
                    customerName = custPreviewName,
                    onStatus = { emitToast(it) },
                )
                updateCheckoutDraft { it.copy(isPushingPos = false) }
                res.onSuccess {
                    finalizeSaleInternal(ref, sub, vat, total, costTotal, spCash, spBank, empOwes)
                }.onFailure { err ->
                    emitToast(err.message ?: "POS push failed")
                }
            }
        } else {
            finalizeSaleInternal(ref, sub, vat, total, costTotal, spCash, spBank, empOwes)
        }
    }

    private fun finalizeSaleInternal(
        ref: String,
        sub: Double,
        vat: Double,
        total: Double,
        costTotal: Double,
        spCash: Double,
        spBank: Double,
        empOwes: Boolean,
    ) {
        val ui = _uiState.value
        val cart = ui.cart
        val draft = ui.checkoutDraft
        val cur = ui.appState.currency

        var paidCash = 0.0
        var paidBank = 0.0
        var paidWallet = 0.0
        var creditAmt = 0.0

        val existingCust = if (draft.selectedCustomerId != 0) {
            ui.appState.customers.firstOrNull { it.id == draft.selectedCustomerId }
        } else null

        if (draft.method == PaymentMethod.WALLET) {
            val avail = existingCust?.wallet ?: 0.0
            if (avail <= 0.0) {
                val nm = existingCust?.name ?: draft.newCustomerName.ifBlank { "Customer" }
                emitToast("$nm has ${FormatUtils.money(0.0, cur)} in Advance Wallet.")
                return
            }
            paidWallet = min(avail, total)
            creditAmt = max(0.0, total - paidWallet)
        } else {
            when (draft.method) {
                PaymentMethod.POS_PUSH, PaymentMethod.TRANSFER, PaymentMethod.POS -> paidBank = total
                PaymentMethod.CASH -> paidCash = total
                PaymentMethod.CREDIT -> creditAmt = total
                PaymentMethod.SPLIT -> {
                    paidCash = spCash
                    paidBank = spBank
                    creditAmt = max(0.0, total - paidCash - paidBank)
                }
                PaymentMethod.WALLET -> Unit
            }
        }

        val ts = FormatUtils.nowStr()
        val stockSummary = mutableListOf<StockRemainingInfo>()
        var createdSale: SaleRecord? = null
        var updatedStateSnapshot: AppState? = null

        commit { st0 ->
            var st = st0
            val customers = st.customers.toMutableList()
            var custId = draft.selectedCustomerId
            var custName = draft.walkInNote.trim().ifBlank { "Walk-in Customer" }
            var custPhone = ""

            val needsCustomer = draft.method == PaymentMethod.CREDIT ||
                draft.method == PaymentMethod.WALLET ||
                empOwes ||
                (draft.method == PaymentMethod.SPLIT && creditAmt > 0.0)

            if (needsCustomer && custId == 0 && draft.newCustomerName.trim().isNotEmpty()) {
                val (ncId, s1) = allocId(st); st = s1
                val nc = Customer(
                    id = ncId,
                    name = draft.newCustomerName.trim(),
                    phone = draft.newCustomerPhone.trim(),
                )
                customers.add(nc)
                custId = ncId
            }

            if (custId != 0) {
                val cIdx = customers.indexOfFirst { it.id == custId }
                if (cIdx >= 0) {
                    val c = customers[cIdx]
                    custName = c.name
                    custPhone = c.phone
                    val addedEmpties = if (empOwes) cart.filter { it.hasEmpty }.sumOf { it.qty } else 0
                    customers[cIdx] = c.copy(
                        totalBought = c.totalBought + total,
                        totalPaid = c.totalPaid + paidCash + paidBank + paidWallet,
                        balance = c.balance + creditAmt,
                        wallet = if (draft.method == PaymentMethod.WALLET) (c.wallet - paidWallet).coerceAtLeast(0.0) else c.wallet,
                        emptiesOwed = c.emptiesOwed + addedEmpties,
                    )
                }
            }

            val skus = st.skus.toMutableList()
            val ledger = st.ledger.toMutableList()
            stockSummary.clear()
            for (c in cart) {
                val sIdx = skus.indexOfFirst { it.id == c.skuId }
                if (sIdx < 0) continue
                val s = skus[sIdx]
                val before = s.currentQty
                val units = c.qty * c.multiplier
                val after = max(0, before - units)
                val updatedSerials = if (c.trackSerial && c.serial.isNotBlank()) {
                    s.serials.filter { it != c.serial }
                } else s.serials
                skus[sIdx] = s.copy(currentQty = after, serials = updatedSerials)
                stockSummary.add(
                    StockRemainingInfo(
                        name = s.name,
                        left = after,
                        unit = s.unit,
                        reorderLevel = s.reorderLevel,
                    )
                )
                val (ledId, s1) = allocId(st); st = s1
                val serialTag = if (c.serial.isNotBlank()) " [${c.serial}]" else ""
                ledger.add(
                    LedgerEntry(
                        id = ledId, skuId = s.id, skuCode = s.skuCode, skuName = s.name,
                        movementType = "SALE", qtyBefore = before, qtyChange = -units, qtyAfter = after,
                        unitCost = s.costPrice, ref = ref,
                        reason = "Sold ${c.qty} ${c.unitLabel}$serialTag", createdAt = ts,
                    )
                )
            }

            val (saleId, s2) = allocId(st); st = s2
            val sale = SaleRecord(
                id = saleId, ref = ref, items = cart.toList(), subtotal = sub, vatTotal = vat,
                total = total, costTotal = costTotal, method = draft.method.code,
                paidCash = paidCash, paidBank = paidBank, paidWallet = paidWallet,
                creditAmt = creditAmt, custId = custId, custName = custName,
                custPhone = custPhone, cashierName = draft.cashierName.trim(), createdAt = ts,
            )
            createdSale = sale
            st.copy(
                customers = customers,
                skus = skus,
                ledger = ledger,
                sales = listOf(sale) + st.sales,
                activeCashier = draft.cashierName.trim().ifBlank { st.activeCashier },
            ).also { updatedStateSnapshot = it }
        }

        val finalSale = createdSale ?: return
        val snap = updatedStateSnapshot ?: return
        val printLines = FormatUtils.buildSaleReceiptLines(snap, finalSale, ascii = true)
        val previewText = FormatUtils.buildSaleReceiptLines(snap, finalSale, ascii = false)
            .joinToString("\n") { it.text }
        val itemTxt = finalSale.items.joinToString("\n") { i ->
            val imei = if (i.serial.isNotBlank()) " IMEI:${i.serial}" else ""
            "- ${i.name} (${i.qty} ${i.unitLabel})$imei = ${FormatUtils.money(i.qty * i.unitPrice, snap.currency)}"
        }
        val soldByLine = if (finalSale.cashierName.isNotBlank()) "\nSold by: ${finalSale.cashierName}" else ""
        val waMsg = "*${snap.shopName}*\nReceipt: ${finalSale.ref}$soldByLine\n$itemTxt\n*TOTAL: ${FormatUtils.money(finalSale.total, snap.currency)}*"
        val waUrl = FormatUtils.encodeWaUrl(finalSale.custPhone, waMsg)

        _events.tryEmit(UiEvent.TriggerVibration)
        _uiState.update {
            it.copy(
                cart = emptyList(),
                activeModal = ActiveModal.Receipt(
                    SaleReceiptData(
                        sale = finalSale,
                        stockRemaining = stockSummary.toList(),
                        previewText = previewText,
                        printLines = printLines,
                        whatsappUrl = waUrl,
                    )
                ),
            )
        }
    }

    // STOCK
    fun setSkuSearch(q: String) { _uiState.update { it.copy(skuSearch = q) } }
    fun setSkuCategory(cat: String) { _uiState.update { it.copy(skuCategory = cat) } }
    fun setSkuAlertFilter(al: String) { _uiState.update { it.copy(skuAlertFilter = al) } }

    fun requestEditSku(skuId: Int) {
        if (!canManageCatalog()) {
            emitToast("Only Owners and Managers can edit products and prices.")
            return
        }
        requireOwner("edit product") {
            _uiState.update { it.copy(activeModal = ActiveModal.SkuForm(skuId = skuId)) }
        }
    }

    fun saveSku(editId: Int?, skuData: SkuItem, openingQty: Int, editedQty: Int? = null): String? {
        if (!canManageCatalog()) return "Only Owners and Managers can save products or prices."
        val st0 = _uiState.value.appState
        val code = skuData.skuCode.trim().uppercase()
        val barcode = skuData.barcode.trim()
        val normBarcode = normalizeBarcode(barcode)
        if (code.isEmpty() || skuData.name.trim().isEmpty()) return "SKU Code and Product Name are required."
        if (editId != null) {
            if (normBarcode.isNotEmpty() && st0.skus.any { it.id != editId && normalizeBarcode(it.barcode) == normBarcode }) {
                return "Barcode already exists on another product."
            }
            commit { st ->
                val prev = st.skus.firstOrNull { it.id == editId }
                val targetQty = editedQty?.let { max(0, it) } ?: (prev?.currentQty ?: 0)
                val updatedSkus = st.skus.map {
                    if (it.id == editId) {
                        skuData.copy(
                            id = it.id,
                            skuCode = it.skuCode,
                            barcode = barcode,
                            currentQty = targetQty,
                        )
                    } else it
                }
                if (prev != null && targetQty != prev.currentQty) {
                    val (ledId, s1) = allocId(st)
                    val entry = LedgerEntry(
                        id = ledId,
                        skuId = prev.id,
                        skuCode = prev.skuCode,
                        skuName = skuData.name.trim(),
                        movementType = "ADJUST",
                        qtyBefore = prev.currentQty,
                        qtyChange = targetQty - prev.currentQty,
                        qtyAfter = targetQty,
                        unitCost = skuData.costPrice,
                        ref = "EDIT-${prev.skuCode}",
                        reason = "Manual quantity edit",
                        createdAt = FormatUtils.nowStr(),
                    )
                    s1.copy(skus = updatedSkus, ledger = s1.ledger + entry)
                } else {
                    st.copy(skus = updatedSkus)
                }
            }
            emitToast("Product updated")
        } else {
            if (st0.skus.any { it.skuCode.equals(code, ignoreCase = true) }) {
                return "SKU code already exists."
            }
            if (normBarcode.isNotEmpty() && st0.skus.any { normalizeBarcode(it.barcode) == normBarcode }) {
                return "Barcode already exists."
            }
            val finalOpen = if (skuData.trackSerial && skuData.serials.isNotEmpty()) {
                skuData.serials.size
            } else max(0, openingQty)
            commit { st ->
                val (newId, s1) = allocId(st)
                val sku = skuData.copy(id = newId, skuCode = code, barcode = barcode, currentQty = finalOpen)
                val ledger = s1.ledger.toMutableList()
                var s2 = s1
                if (finalOpen > 0) {
                    val (ledId, s3) = allocId(s1); s2 = s3
                    ledger.add(
                        LedgerEntry(
                            id = ledId, skuId = newId, skuCode = code, skuName = sku.name,
                            movementType = "OPENING", qtyBefore = 0, qtyChange = finalOpen,
                            qtyAfter = finalOpen, unitCost = sku.costPrice,
                            ref = "OPEN-$code", reason = "Opening stock", createdAt = FormatUtils.nowStr(),
                        )
                    )
                }
                s2.copy(skus = s2.skus + sku, ledger = ledger)
            }
            emitToast("Product added")
        }
        dismissModal()
        return null
    }

    fun saveMovement(
        skuId: Int,
        type: String, // RECEIPT or ISSUE
        mode: String, // UNIT or BULK
        rawQty: Int,
        newCostInput: Double,
        newSerialsRaw: String,
        payCredit: Boolean,
        supplierId: Int,
        note: String,
        applyInflationPrice: Double? = null,
    ): String? {
        if (!canManageCatalog()) return "Only Owners and Managers can restock or adjust inventory."
        val st0 = _uiState.value.appState
        val sku = st0.skus.firstOrNull { it.id == skuId } ?: return "Product not found"
        if (rawQty <= 0) return "Quantity must be at least 1"
        val mult = if (mode == "BULK") sku.packSize.coerceAtLeast(1) else 1
        val units = rawQty * mult
        val before = sku.currentQty
        val delta = if (type == "RECEIPT") units else -units
        val after = before + delta
        if (after < 0) return "Only $before ${sku.unit} left."
        if (type == "RECEIPT" && payCredit && supplierId == 0) {
            return "Add a supplier first."
        }
        val cost = max(0.0, newCostInput)
        val addedSerials = newSerialsRaw.split(Regex("\\r?\\n")).map { it.trim() }.filter { it.isNotEmpty() }

        commit { st ->
            val skus = st.skus.map {
                if (it.id == skuId) {
                    if (type == "RECEIPT") {
                        it.copy(
                            currentQty = after,
                            costPrice = cost,
                            sellingPrice = applyInflationPrice ?: it.sellingPrice,
                            serials = if (it.trackSerial) it.serials + addedSerials else it.serials,
                        )
                    } else {
                        it.copy(currentQty = after)
                    }
                } else it
            }
            val suppliers = if (type == "RECEIPT" && payCredit) {
                st.suppliers.map { sp ->
                    if (sp.id == supplierId) sp.copy(balance = sp.balance + units * cost) else sp
                }
            } else st.suppliers

            val (ledId, s1) = allocId(st)
            val ledger = s1.ledger + LedgerEntry(
                id = ledId, skuId = sku.id, skuCode = sku.skuCode, skuName = sku.name,
                movementType = type, qtyBefore = before, qtyChange = delta, qtyAfter = after,
                unitCost = cost, ref = note.ifBlank { "-" },
                reason = if (type == "RECEIPT") "Restock ${rawQty}x$mult" else note.ifBlank { "Damage" },
                createdAt = FormatUtils.nowStr(),
            )
            s1.copy(skus = skus, suppliers = suppliers, ledger = ledger)
        }
        dismissModal()
        emitToast("Stock updated")
        return null
    }

    fun importBulkCsv(rawText: String) {
        if (!canManageCatalog()) {
            emitToast("Only Owners and Managers can import products.")
            return
        }
        var added = 0
        commit { st0 ->
            var st = st0
            val skus = st.skus.toMutableList()
            val lines = rawText.split(Regex("\\r?\\n")).map { it.trim() }.filter { it.isNotEmpty() }
            for (line in lines) {
                val p = line.split(",").map { it.trim() }
                val code = p.getOrNull(0)?.uppercase().orEmpty()
                val name = p.getOrNull(1).orEmpty()
                if (code.isEmpty() || name.isEmpty() || skus.any { it.skuCode == code }) continue
                val (newId, s1) = allocId(st); st = s1
                skus.add(
                    SkuItem(
                        id = newId,
                        skuCode = code,
                        name = name,
                        category = p.getOrNull(2)?.ifBlank { "General" } ?: "General",
                        unit = p.getOrNull(3)?.ifBlank { "pcs" } ?: "pcs",
                        costPrice = p.getOrNull(4)?.toDoubleOrNull() ?: 0.0,
                        sellingPrice = p.getOrNull(5)?.toDoubleOrNull() ?: 0.0,
                        currentQty = p.getOrNull(6)?.toIntOrNull() ?: 0,
                        barcode = p.getOrNull(7).orEmpty(),
                    )
                )
                added++
            }
            st.copy(skus = skus)
        }
        dismissModal()
        emitToast("Imported $added product(s)")
    }

    fun openInventoryAlerts(filter: String = "ALL") {
        _uiState.update {
            val snap = InventoryAlertEngine.compute(it.appState, it.alertSettings.slowMovingDays)
            it.copy(
                alertsSnapshot = snap,
                activeModal = ActiveModal.InventoryAlerts(initialFilter = filter),
            )
        }
    }

    fun updateAlertSettings(settings: AlertSettings) {
        alertPrefs?.saveSettings(settings)
        _uiState.update {
            val snap = InventoryAlertEngine.compute(it.appState, settings.slowMovingDays)
            it.copy(alertSettings = settings, alertsSnapshot = snap)
        }
        _events.tryEmit(UiEvent.ScheduleAlertReminder(settings))
        _events.tryEmit(UiEvent.EvaluateAlerts(force = false))
    }

    fun requestSendAlertsNow() {
        _events.tryEmit(UiEvent.EvaluateAlerts(force = true))
    }

    fun shareAlertsWhatsApp() {
        val st = _uiState.value.appState
        val snap = _uiState.value.alertsSnapshot
        val msg = InventoryAlertEngine.buildWhatsAppDigest(
            shopName = st.shopName,
            currency = st.currency,
            sellerMode = st.sellerMode,
            snapshot = snap,
        )
        _events.tryEmit(UiEvent.OpenUrl(FormatUtils.encodeWaUrl(st.ownerPhone, msg)))
    }

    fun promoDiscount(skuId: Int, keepAlertsOpen: Boolean = false) {
        if (!canManageCatalog()) {
            emitToast("Only Owners and Managers can discount products.")
            return
        }
        requireOwner("discount dead stock") {
            val sku = _uiState.value.appState.skus.firstOrNull { it.id == skuId } ?: return@requireOwner
            val discounted = max(sku.costPrice, floor((sku.sellingPrice * 0.9) / 10.0) * 10.0)
            commit { st ->
                st.copy(skus = st.skus.map { if (it.id == skuId) it.copy(sellingPrice = discounted) else it })
            }
            emitToast("${sku.name} discounted to ${FormatUtils.money(discounted, _uiState.value.appState.currency)}")
            _uiState.update {
                it.copy(
                    activeModal = if (keepAlertsOpen) ActiveModal.InventoryAlerts("SLOW") else ActiveModal.MarketRun
                )
            }
        }
    }

    fun sendMarketOrderWhatsApp() {
        val st = _uiState.value.appState
        val low = st.skus.filter { it.currentQty <= it.reorderLevel }
        if (low.isEmpty()) return
        val lines = low.joinToString("\n") { s ->
            val ps = s.packSize.coerceAtLeast(1)
            val needUnits = max(ps, s.reorderLevel * 2 - s.currentQty)
            val buyCtns = if (ps > 1) ceil(needUnits.toDouble() / ps).toInt() else needUnits
            val unitLabel = if (ps > 1) s.bulkUnit.ifBlank { "carton" } else s.unit
            "- $buyCtns $unitLabel ${s.name}"
        }
        val msg = "*${st.shopName} - MARKET RESTOCK ORDER*\n$lines"
        _events.tryEmit(UiEvent.OpenUrl(FormatUtils.encodeWaUrl("", msg)))
    }

    fun shareWaCatalog() {
        val st = _uiState.value.appState
        if (st.skus.none { it.currentQty > 0 }) {
            emitToast("No in-stock products")
            return
        }
        val msg = FormatUtils.buildCatalogMessage(st)
        _events.tryEmit(UiEvent.OpenUrl(FormatUtils.encodeWaUrl("", msg)))
    }

    // STOCK TAKING & RECONCILIATION
    fun setActiveStockTake(id: Int) {
        commit { it.copy(activeStockTakeId = id) }
    }

    fun openNewStockTake() {
        if (!canManageCatalog()) {
            emitToast("Only Owners and Managers can start stock takes.")
            return
        }
        if (_uiState.value.appState.skus.isEmpty()) {
            emitToast("Add products first")
            return
        }
        _uiState.update { it.copy(activeModal = ActiveModal.NewStockTake) }
    }

    fun createStockTake(title: String, scope: String) {
        val st0 = _uiState.value.appState
        val filtered = st0.skus.filter { scope.isEmpty() || it.category == scope }
        if (filtered.isEmpty()) {
            emitToast("No products in selected category.")
            return
        }
        val tdCompact = FormatUtils.todayStr().replace("-", "")
        commit { st ->
            val (newId, s1) = allocId(st)
            val ref = "ST-$tdCompact-${(s1.stockTakes.size + 1).toString().padStart(3, '0')}"
            val session = StockTakeSession(
                id = newId,
                refCode = ref,
                title = title.trim().ifBlank { "Shelf Count ${FormatUtils.todayStr()}" },
                scope = scope.ifBlank { "All" },
                status = "DRAFT",
                createdAt = FormatUtils.nowStr(),
                items = filtered.map { s ->
                    StockTakeItem(
                        skuId = s.id, skuCode = s.skuCode, barcode = s.barcode,
                        name = s.name, unit = s.unit, unitCost = s.costPrice,
                        systemQty = s.currentQty, countedQty = null,
                    )
                },
            )
            s1.copy(stockTakes = listOf(session) + s1.stockTakes, activeStockTakeId = newId)
        }
        dismissModal()
        _uiState.update { it.copy(currentTab = MainTab.COUNT, countSubTab = CountSubTab.COUNT) }
    }

    fun stepStockTakeItem(stId: Int, skuId: Int, delta: Int) {
        commit { st ->
            st.copy(
                stockTakes = st.stockTakes.map { ses ->
                    if (ses.id != stId) ses else ses.copy(
                        items = ses.items.map { item ->
                            if (item.skuId != skuId) item else {
                                val next = max(0, (item.countedQty ?: 0) + delta)
                                item.copy(countedQty = next)
                            }
                        }
                    )
                }
            )
        }
    }

    fun setStockTakeItemQty(stId: Int, skuId: Int, rawVal: String) {
        val parsed = if (rawVal.isBlank()) null else max(0, rawVal.toIntOrNull() ?: 0)
        commit { st ->
            st.copy(
                stockTakes = st.stockTakes.map { ses ->
                    if (ses.id != stId) ses else ses.copy(
                        items = ses.items.map { if (it.skuId == skuId) it.copy(countedQty = parsed) else it }
                    )
                }
            )
        }
    }

    fun quickCount(stId: Int, code: String) {
        val raw = code.trim().lowercase()
        val norm = normalizeBarcode(code)
        if (raw.isEmpty()) return
        val session = _uiState.value.appState.stockTakes.firstOrNull { it.id == stId } ?: return
        val item = session.items.firstOrNull {
            it.skuCode.trim().lowercase() == raw ||
                it.barcode.trim().lowercase() == raw ||
                (norm.isNotEmpty() && (normalizeBarcode(it.barcode) == norm || normalizeBarcode(it.skuCode) == norm))
        }
        if (item == null) {
            emitToast("Not found: $code")
            return
        }
        stepStockTakeItem(stId, item.skuId, 1)
        _uiState.update { it.copy(highlightedSkuId = item.skuId) }
        emitToast("${item.skuCode}: ${(item.countedQty ?: 0) + 1}")
    }

    fun submitStockTake(stId: Int) {
        val session = _uiState.value.appState.stockTakes.firstOrNull { it.id == stId } ?: return
        if (session.items.none { it.countedQty != null }) {
            emitToast("Count at least 1 item")
            return
        }
        commit { st ->
            st.copy(stockTakes = st.stockTakes.map { if (it.id == stId) it.copy(status = "COUNTED") else it })
        }
        _uiState.update { it.copy(countSubTab = CountSubTab.RECONCILIATION) }
    }

    fun reopenStockTake(stId: Int) {
        commit { st ->
            st.copy(stockTakes = st.stockTakes.map { if (it.id == stId) it.copy(status = "DRAFT") else it })
        }
        _uiState.update { it.copy(countSubTab = CountSubTab.COUNT) }
    }

    fun setRecReason(stId: Int, skuId: Int, reason: String) {
        commit { st ->
            st.copy(
                stockTakes = st.stockTakes.map { ses ->
                    if (ses.id != stId) ses else ses.copy(
                        items = ses.items.map { if (it.skuId == skuId) it.copy(reasonCode = reason) else it }
                    )
                }
            )
        }
    }

    fun requestApproveReconciliation(stId: Int) {
        if (!canManageCatalog()) {
            emitToast("Only Owners and Managers can approve stock reconciliations.")
            return
        }
        requireOwner("approve reconciliation") {
            _uiState.update {
                it.copy(
                    activeModal = ActiveModal.ConfirmAction(
                        title = "Approve & Adjust Stock?",
                        message = "This will update your live shelf quantities to match your physical count and write reconciliation entries to the audit ledger.",
                        confirmLabel = "Approve & Adjust",
                        onConfirm = { performApproveReconciliation(stId) },
                    )
                )
            }
        }
    }

    private fun performApproveReconciliation(stId: Int) {
        commit { st0 ->
            var st = st0
            val skus = st.skus.toMutableList()
            val ledger = st.ledger.toMutableList()
            val stockTakes = st.stockTakes.map { ses ->
                if (ses.id != stId) ses else {
                    val updatedItems = ses.items.map { item ->
                        if (item.countedQty == null) item else {
                            val sIdx = skus.indexOfFirst { it.id == item.skuId }
                            if (sIdx < 0) item else {
                                val s = skus[sIdx]
                                val before = s.currentQty
                                if (item.countedQty != before) {
                                    skus[sIdx] = s.copy(currentQty = item.countedQty)
                                    val (ledId, s1) = allocId(st); st = s1
                                    ledger.add(
                                        LedgerEntry(
                                            id = ledId, skuId = s.id, skuCode = s.skuCode,
                                            skuName = s.name, movementType = "RECONCILIATION",
                                            qtyBefore = before, qtyChange = item.countedQty - before,
                                            qtyAfter = item.countedQty, unitCost = item.unitCost,
                                            ref = ses.refCode,
                                            reason = item.reasonCode.ifBlank { "Reconciliation" },
                                            createdAt = FormatUtils.nowStr(),
                                        )
                                    )
                                }
                                item.copy(recSysQty = before)
                            }
                        }
                    }
                    ses.copy(status = "RECONCILED", items = updatedItems)
                }
            }
            st.copy(skus = skus, ledger = ledger, stockTakes = stockTakes)
        }
        dismissModal()
        emitToast("Reconciled!")
    }

    fun exportRecCsv(stId: Int) {
        val st = _uiState.value.appState.stockTakes.firstOrNull { it.id == stId } ?: return
        _events.tryEmit(
            UiEvent.SaveFile(
                filename = "${st.refCode}_reconciliation.csv",
                mimeType = "text/csv",
                content = FormatUtils.buildRecCsv(st),
            )
        )
    }

    // CASH / TILL / POS CASHBACK / PARTIES / EXPENSES / TAX
    fun sendOgaSummary() {
        val st = _uiState.value.appState
        val msg = FormatUtils.buildOgaSummaryMessage(st)
        _events.tryEmit(UiEvent.OpenUrl(FormatUtils.encodeWaUrl(st.ownerPhone, msg)))
    }

    fun closeTill(expected: Double, countedRaw: String) {
        if (!canManageCatalog()) {
            emitToast("Only Owners and Managers can close the till.")
            return
        }
        val counted = countedRaw.toDoubleOrNull()
        if (counted == null) {
            emitToast("Enter counted physical cash")
            return
        }
        commit { st ->
            val (dcId, s1) = allocId(st)
            val dc = DayClose(
                id = dcId,
                expected = expected,
                counted = counted,
                diff = counted - expected,
                createdAt = FormatUtils.nowStr(),
            )
            s1.copy(dayCloses = listOf(dc) + s1.dayCloses)
        }
        emitToast("Till closed")
    }

    fun addCashback(type: String, amountRaw: String, feeRaw: String, feeInCash: Boolean) {
        if (!canWriteOps()) {
            emitToast("Read-only Auditor access cannot log cashback.")
            return
        }
        val amt = amountRaw.toDoubleOrNull() ?: 0.0
        if (amt < 100.0) {
            emitToast("Enter amount (min 100)")
            return
        }
        val fee = feeRaw.toDoubleOrNull() ?: 0.0
        commit { st ->
            val (txId, s1) = allocId(st)
            val tx = CashbackTx(
                id = txId, type = type, amount = amt, fee = fee,
                feeInCash = feeInCash, createdAt = FormatUtils.nowStr(),
            )
            s1.copy(cashback = listOf(tx) + s1.cashback)
        }
        emitToast("POS logged")
    }

    fun addExpense(desc: String, amountRaw: String, fromTill: Boolean) {
        if (!canWriteOps()) {
            emitToast("Read-only Auditor access cannot record expenses.")
            return
        }
        val amt = amountRaw.toDoubleOrNull() ?: 0.0
        if (desc.trim().isEmpty() || amt <= 0.0) {
            emitToast("Enter description and valid amount")
            return
        }
        commit { st ->
            val (eId, s1) = allocId(st)
            val exp = Expense(
                id = eId, desc = desc.trim(), amount = amt,
                fromTill = fromTill, createdAt = FormatUtils.nowStr(),
            )
            s1.copy(expenses = listOf(exp) + s1.expenses)
        }
        emitToast("Expense saved")
    }

    fun saveParty(kind: String, name: String, phone: String) {
        if (kind == "supp" && !canManageCatalog()) {
            emitToast("Only Owners and Managers can add suppliers.")
            return
        }
        if (!canWriteOps()) {
            emitToast("Read-only Auditor access cannot add customers or suppliers.")
            return
        }
        if (name.trim().isEmpty()) {
            emitToast("Name is required")
            return
        }
        commit { st ->
            val (id, s1) = allocId(st)
            if (kind == "cust") {
                s1.copy(customers = s1.customers + Customer(id = id, name = name.trim(), phone = phone.trim()))
            } else {
                s1.copy(suppliers = s1.suppliers + Supplier(id = id, name = name.trim(), phone = phone.trim()))
            }
        }
        dismissModal()
        emitToast(if (kind == "cust") "Customer added" else "Supplier added")
    }

    fun returnCustomerEmpty(custId: Int, qtyReturned: Int) {
        if (!canWriteOps()) {
            emitToast("Read-only Auditor access cannot update empties.")
            return
        }
        if (qtyReturned <= 0) return
        commit { st ->
            st.copy(
                customers = st.customers.map {
                    if (it.id == custId) it.copy(emptiesOwed = max(0, it.emptiesOwed - qtyReturned)) else it
                }
            )
        }
        dismissModal()
        emitToast("Updated empties")
    }

    fun submitDebtOrWalletPayment(
        kind: String, // cust, supp, wallet
        partyId: Int,
        amountRaw: String,
        method: String,
        layawayNote: String,
    ) {
        if (kind == "supp" && !canManageCatalog()) {
            emitToast("Only Owners and Managers can record supplier payments.")
            return
        }
        if (!canWriteOps()) {
            emitToast("Read-only Auditor access cannot record payments.")
            return
        }
        val rawAmt = amountRaw.toDoubleOrNull() ?: 0.0
        if (rawAmt <= 0.0) {
            emitToast("Enter a valid amount")
            return
        }
        commit { st0 ->
            var st = st0
            val ledger = st.ledger.toMutableList()
            if (kind == "wallet") {
                val customers = st.customers.map { c ->
                    if (c.id == partyId) {
                        val (ledId, s1) = allocId(st); st = s1
                        ledger.add(
                            LedgerEntry(
                                id = ledId, movementType = "WALLET_IN", method = method,
                                amount = rawAmt, ref = c.name,
                                reason = "Advance wallet deposit ($method)", createdAt = FormatUtils.nowStr(),
                            )
                        )
                        c.copy(wallet = c.wallet + rawAmt, layawayNote = layawayNote.trim())
                    } else c
                }
                st.copy(customers = customers, ledger = ledger)
            } else if (kind == "cust") {
                val customers = st.customers.map { c ->
                    if (c.id == partyId) {
                        val amt = min(c.balance, rawAmt)
                        val (ledId, s1) = allocId(st); st = s1
                        ledger.add(
                            LedgerEntry(
                                id = ledId, movementType = "DEBT_PAY", method = method,
                                amount = amt, ref = c.name,
                                reason = "Debt paid ($method)", createdAt = FormatUtils.nowStr(),
                            )
                        )
                        c.copy(balance = c.balance - amt, totalPaid = c.totalPaid + amt)
                    } else c
                }
                st.copy(customers = customers, ledger = ledger)
            } else {
                val suppliers = st.suppliers.map { sp ->
                    if (sp.id == partyId) {
                        val amt = min(sp.balance, rawAmt)
                        val (ledId, s1) = allocId(st); st = s1
                        ledger.add(
                            LedgerEntry(
                                id = ledId, movementType = "SUPP_PAY", method = method,
                                amount = amt, ref = sp.name,
                                reason = "Supplier paid ($method)", createdAt = FormatUtils.nowStr(),
                            )
                        )
                        sp.copy(balance = sp.balance - amt)
                    } else sp
                }
                st.copy(suppliers = suppliers, ledger = ledger)
            }
        }
        dismissModal()
        emitToast("Saved")
    }

    // SETTINGS / BACKUP / EXPORT
    fun saveSettings(
        shopName: String,
        lang: String,
        ownerPhone: String,
        bankInfo: String,
        bridgeUrl: String,
        enableVat: Boolean,
        vatRateRaw: String,
        printMode: String,
        currency: String,
        pin: String,
        staffNamesRaw: String = "",
    ): String? {
        if (!isBizOwnerRole()) return "Only the business Owner can change global business settings."
        if (!pin.matches(Regex("^\\d{4}$"))) return "4-digit PIN required."
        val staffList = staffNamesRaw
            .split(",")
            .map { it.trim().take(60) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(30)
        commit { st ->
            st.copy(
                shopName = shopName.trim().ifBlank { "StockPulse NG Store" },
                lang = lang,
                ownerPhone = ownerPhone.trim(),
                bankInfo = bankInfo.trim(),
                bridgeUrl = bridgeUrl.trim(),
                enableVat = enableVat,
                vatRate = max(0.0, vatRateRaw.toDoubleOrNull() ?: 7.5),
                printMode = printMode,
                currency = currency,
                pin = pin,
                staffNames = staffList,
                activeCashier = if (st.activeCashier in staffList || st.activeCashier == "Owner") st.activeCashier else "",
            )
        }
        dismissModal()
        emitToast("Settings saved")
        return null
    }

    fun exportBackupJson() {
        val json = repository.exportJson(_uiState.value.appState)
        _events.tryEmit(
            UiEvent.SaveFile(
                filename = "stockpulse_ng_${FormatUtils.todayStr()}.json",
                mimeType = "application/json",
                content = json,
            )
        )
    }

    fun exportTaxCsv() {
        val csv = FormatUtils.buildTaxCsv(_uiState.value.appState)
        _events.tryEmit(
            UiEvent.SaveFile(
                filename = "tax_sales_${FormatUtils.todayStr()}.csv",
                mimeType = "text/csv",
                content = csv,
            )
        )
    }

    fun restoreJson(rawJson: String) {
        val parsed = repository.parseJsonBackup(rawJson)
        if (parsed == null) {
            emitToast("Invalid backup JSON file")
            return
        }
        replaceAll(parsed, "Restored backup successfully")
    }

    fun requestWipeAll() {
        _uiState.update {
            it.copy(
                activeModal = ActiveModal.ConfirmAction(
                    title = "Reset All Data?",
                    message = "This will permanently erase all products, sales, customers, suppliers, stock counts, and audit records from your cloud shop.",
                    confirmLabel = "Erase ALL Data",
                    onConfirm = {
                        _uiState.update { s -> s.copy(cart = emptyList(), activeModal = null, voiceFeedback = null) }
                        replaceAll(AppState(), "All data reset")
                    },
                )
            )
        }
    }

    fun triggerPrintForReceipt(data: SaleReceiptData) {
        when (_uiState.value.appState.printMode) {
            "RAWBT" -> _events.tryEmit(UiEvent.PrintRawBt(data.printLines))
            "BLUETOOTH" -> emitToast("Bluetooth printing requires RawBT bridge on Android. Launching RawBT or Print...")
                .also { _events.tryEmit(UiEvent.PrintReceipt(data.sale.ref, data.previewText)) }
            else -> _events.tryEmit(UiEvent.PrintReceipt(data.sale.ref, data.previewText))
        }
    }

    fun triggerRawBtPrint(data: SaleReceiptData) {
        _events.tryEmit(UiEvent.PrintRawBt(data.printLines))
    }

    fun triggerWhatsApp(url: String) {
        _events.tryEmit(UiEvent.OpenUrl(url))
    }
}
