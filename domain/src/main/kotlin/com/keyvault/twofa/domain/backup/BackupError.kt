package com.keyvault.twofa.domain.backup

sealed interface BackupError {
    /** AES-GCM cannot tell a wrong password from a modified file; both end here. */
    data object WrongPasswordOrCorrupted : BackupError
    data object UnsupportedFormat : BackupError
    data class UnsupportedVersion(val version: Int?) : BackupError
    data object MalformedFile : BackupError
    data object KdfParamsOutOfRange : BackupError
    data class InvalidEntry(val index: Int) : BackupError
    data object FileTooLarge : BackupError
    data object EmptyVault : BackupError
}
