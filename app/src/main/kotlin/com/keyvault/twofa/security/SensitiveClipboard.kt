package com.keyvault.twofa.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

interface SecureClipboard {
    fun copySensitive(label: String, text: String)
}

/**
 * Marks copied OTP codes as sensitive so the Android 13+ clipboard overlay shows "•••" instead of
 * the code (and keyboards that honour the flag do not show it in suggestions).
 */
@Singleton
class SensitiveClipboard @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : SecureClipboard {

    override fun copySensitive(label: String, text: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(sensitiveExtraKey(), true)
        }
        clipboard.setPrimaryClip(clip)
    }

    /** Below API 33 the platform constant does not exist; the documented raw key is honoured by some OEM UIs. */
    private fun sensitiveExtraKey(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ClipDescription.EXTRA_IS_SENSITIVE
        else "android.content.extra.IS_SENSITIVE"
}
