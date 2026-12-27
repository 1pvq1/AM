package com.example.androidmaiden.presentation.ui.screens.settings.llm

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.example.androidmaiden.domain.models.*
import com.example.androidmaiden.presentation.ui.theme.core.*

@Composable
internal fun IntegrityLabel(state: ModelIntegrity) {
    val label = when (state) {
        ModelIntegrity.Unverified -> "Unverified"
        ModelIntegrity.AwaitingTrust -> "Unverified · review required"
        ModelIntegrity.Checking -> "Checking files…"
        ModelIntegrity.Interrupted -> "Check interrupted · verify again"
        ModelIntegrity.Unavailable -> "Check unavailable · check file access"
        ModelIntegrity.Changed -> "Fingerprint changed · review required"
        ModelIntegrity.Verified -> "SHA-256 verified"
        ModelIntegrity.Corrupted -> "Corrupted · integrity check failed"
        ModelIntegrity.Removed -> "Runtime copy removed"
    }
    Text(label, style = MaterialTheme.typography.labelLarge.withTabularFigures(),
        color = when (state) {
            ModelIntegrity.Corrupted -> MaterialTheme.colorScheme.error
            ModelIntegrity.Verified -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        })
}

@Composable
internal fun ModelRollback(job: ModelManifest, router: TierRouter) {
    if (job.replaces == null) return
    val roles by router.library.rollbackRoles.collectAsState()
    val swaps by router.library.swaps.collectAsState()
    val moved = roles[job.id].orEmpty()
    val status = swaps[job.id]
    if (moved.isNotEmpty() || status?.phase == AtomicSwapState.Restored) {
        RollbackControl(job, moved, status) { router.rollback(job, moved) }
    }
}

@Composable
internal fun RollbackControl(job: ModelManifest, roles: Set<String>, status: SwitchStatus?, restore: () -> Unit) {
    var reviewing by remember(job.id, roles) { mutableStateOf(false) }
    val numeric = MaterialTheme.typography.bodyMedium.withTabularFigures()
    val busy = status?.phase in setOf(AtomicSwapState.WaitingForIdle, AtomicSwapState.Validating, AtomicSwapState.Committing)
    Column(Modifier.fillMaxWidth().padding(vertical = AppSpacing.small)) {
        Text(job.entry + " · " + job.revision.take(10), style = numeric)
        if (busy) {
            Text("Waiting for idle, verifying and testing the previous model…")
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            status?.message?.takeIf { it.isNotBlank() }?.let { Text(it, style = numeric) }
            if (roles.isNotEmpty()) TextButton({ reviewing = true }) { Text("Roll back to previous model") }
        }
    }
    if (reviewing && !busy) {
        val names = roles.joinToString { when (it) {
            "tier.fast" -> "Fast"
            "tier.quality" -> "Quality"
            else -> "Active model"
        } }
        AlertDialog(onDismissRequest = { reviewing = false },
            title = { Text("Restore previous model?") },
            text = {
                Text("Restore $names after verification and a short local test. Both versions and their profiles will be kept.\n\n" +
                    job.replaces.orEmpty(), style = numeric)
            },
            confirmButton = { Button({ reviewing = false; restore() }) { Text("Test and restore") } },
            dismissButton = { TextButton({ reviewing = false }) { Text("Cancel") } })
    }
}

@Composable
internal fun ReleaseLabel(scope: String, revision: String?, release: ReleaseState) {
    val numeric = MaterialTheme.typography.labelMedium.withTabularFigures()
    val badge = when (release) {
        ReleaseState.Current -> if (revision == null) "Matches latest release" else "No newer files"
        ReleaseState.UpdateAvailable -> "Update available"
        ReleaseState.NeedsFingerprint -> "Check fingerprint to compare"
        ReleaseState.SourceDiffers -> "Different source build"
        ReleaseState.Unknown -> "Release information unavailable"
        ReleaseState.Unlinked -> null
    }
    Text(listOfNotNull(scope, revision?.take(10), badge)
        .joinToString(" · "), style = numeric, color = MaterialTheme.colorScheme.primary)
}
