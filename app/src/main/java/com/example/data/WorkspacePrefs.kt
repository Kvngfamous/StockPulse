package com.example.data

import android.content.Context
import androidx.core.content.edit

enum class WorkspaceMode {
    LEGACY,
    BUSINESS;

    companion object {
        fun fromRaw(raw: String?): WorkspaceMode =
            entries.firstOrNull { it.name == raw } ?: LEGACY
    }
}

data class SavedWorkspaceSelection(
    val mode: WorkspaceMode = WorkspaceMode.LEGACY,
    val businessId: String = "",
    val branchId: String = "main",
)

/**
 * Client-only preference storing which workspace (LEGACY single-shop vs verified BUSINESS/branch)
 * the current signed-in user is viewing on this device. Real access control is always enforced
 * by Firestore security rules and `/businesses/{businessId}/members/{uid}`.
 */
class WorkspacePrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("stockpulse_workspace_prefs", Context.MODE_PRIVATE)

    fun load(userId: String): SavedWorkspaceSelection {
        if (userId.isBlank()) return SavedWorkspaceSelection()
        val mode = WorkspaceMode.fromRaw(prefs.getString("mode_$userId", WorkspaceMode.LEGACY.name))
        val businessId = prefs.getString("biz_$userId", "").orEmpty()
        val branchId = prefs.getString("branch_$userId", "main").orEmpty().ifBlank { "main" }
        return SavedWorkspaceSelection(mode = mode, businessId = businessId, branchId = branchId)
    }

    fun save(userId: String, mode: WorkspaceMode, businessId: String, branchId: String) {
        if (userId.isBlank()) return
        prefs.edit {
            putString("mode_$userId", mode.name)
            putString("biz_$userId", businessId)
            putString("branch_$userId", branchId.ifBlank { "main" })
        }
    }
}
