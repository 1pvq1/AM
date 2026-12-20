package com.example.androidmaiden.platform.litert

import java.io.*

/** Stores credentials in login Keychain, avoiding command-line secret arguments. */
internal class MacModelVault : ModelVault {
    private val service = "com.example.androidmaiden.huggingface"
    /** Returns null when no entry exists. */
    override fun read(): String? {
        if (!File("/usr/bin/security").exists()) return null
        val process = ProcessBuilder("/usr/bin/security", "find-generic-password", "-s", service,
            "-a", "hub", "-w").redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val token = process.inputStream.bufferedReader().use { it.readText().trim() }
        return token.takeIf { process.waitFor() == 0 && it.isNotBlank() }
    }

    /** Sends the restricted alphanumeric token through a private pipe. */
    override fun save(value: String?) {
        val command = if (value == null) "delete-generic-password -s $service -a hub"
            else "add-generic-password -U -s $service -a hub -w $value"
        val process = ProcessBuilder("/usr/bin/security", "-i").redirectErrorStream(true).start()
        process.outputStream.bufferedWriter().use { it.write(command + "\n") }
        process.inputStream.use { it.copyTo(OutputStream.nullOutputStream()) }
        check(process.waitFor() == 0 && read() == value) { "Keychain update failed. Check access and retry." }
    }
}
