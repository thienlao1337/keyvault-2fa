package com.keyvault.twofa.ui.navigation

import kotlinx.serialization.Serializable

// Type-safe destinations. Secrets are never passed as arguments (back stack state may be persisted).

@Serializable
data object VaultRoute

@Serializable
data object ScanRoute

@Serializable
data object ManualEntryRoute
