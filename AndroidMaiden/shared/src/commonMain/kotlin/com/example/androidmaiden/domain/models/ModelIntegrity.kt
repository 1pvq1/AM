package com.example.androidmaiden.domain.models

/** A release comparison never certifies the bytes on disk. */
enum class ReleaseState { Unlinked, Unknown, NeedsFingerprint, Current, UpdateAvailable, SourceDiffers }

enum class ModelIntegrity {
    Unverified, Checking, Interrupted, Unavailable, AwaitingTrust, Changed, Verified, Corrupted, Removed
}

val ModelManifest.integrity: ModelIntegrity
    get() = when {
        phase == Transfer.Paused || phase == Transfer.Cancelled -> ModelIntegrity.Interrupted
        phase in listOf(Transfer.Queued, Transfer.Downloading, Transfer.Verifying) -> ModelIntegrity.Checking
        copyRemoved -> ModelIntegrity.Removed
        corrupt -> ModelIntegrity.Corrupted
        verificationInterrupted -> ModelIntegrity.Interrupted
        issue != null || phase == Transfer.Failed -> ModelIntegrity.Unavailable
        files.isEmpty() || files.any { !it.verified } -> ModelIntegrity.Unverified
        else -> ModelIntegrity.Verified
    }

/** A manually linked import without an established baseline may be a different build. */
fun releaseState(
    installed: ModelManifest?, source: String?, latest: ModelManifest?, observed: String?,
    sourceDigest: String? = null
): ReleaseState = when {
    source == null -> ReleaseState.Unlinked
    latest == null || latest.modelId != source -> ReleaseState.Unknown
    installed != null && !latest.differsFrom(installed) -> ReleaseState.Current
    installed != null && installed.revision != latest.revision -> ReleaseState.UpdateAvailable
    installed != null -> ReleaseState.SourceDiffers
    observed == null -> ReleaseState.NeedsFingerprint
    latest.hash == observed -> ReleaseState.Current
    sourceDigest == observed -> ReleaseState.UpdateAvailable
    else -> ReleaseState.SourceDiffers
}
