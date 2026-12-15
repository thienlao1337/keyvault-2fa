package com.keyvault.twofa.ui.components

/** "123456" → "123 456", "12345678" → "1234 5678". */
fun formatOtp(code: String): String =
    if (code.length < 6) code else code.substring(0, code.length / 2) + " " + code.substring(code.length / 2)
