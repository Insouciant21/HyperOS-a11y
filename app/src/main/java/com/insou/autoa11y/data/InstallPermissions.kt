package com.insou.autoa11y.data

internal const val OP_INSTALL = "REQUEST_INSTALL_PACKAGES"

// Some ROMs return query-op records from other profiles even with --user current.
internal fun confirmedInstallGrants(
    output: String,
    installed: Set<String>,
    readMode: (String) -> String,
): Set<String> =
    output.lineSequence().map { it.trim() }.filter { it in installed }
        .distinct().filter { pkg ->
            val modes = readMode(pkg).lineSequence().map { it.trim().substringBefore(';') }.toList()
            val uidMode = modes.firstOrNull { it.startsWith("Uid mode: $OP_INSTALL:") }
            if (uidMode != null) uidMode == "Uid mode: $OP_INSTALL: allow"
            else "$OP_INSTALL: allow" in modes
        }.toSet()
