package dev.relay.wirelessadb.core.root

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.relay.wirelessadb.core.model.RootDiagnosticCheck
import dev.relay.wirelessadb.core.model.RootInfo
import dev.relay.wirelessadb.core.model.RootProvider
import dev.relay.wirelessadb.core.model.RootStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class ShellCommandResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false,
    val durationMs: Long = 0L,
) {
    val isSuccess: Boolean get() = !timedOut && exitCode == 0
}

interface ShellExecutor {
    suspend fun execute(
        command: List<String>,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ): ShellCommandResult

    companion object {
        const val DEFAULT_TIMEOUT_MS = 8_000L
    }
}

class ProcessShellExecutor : ShellExecutor {
    override suspend fun execute(
        command: List<String>,
        timeoutMs: Long,
    ): ShellCommandResult = withContext(Dispatchers.IO) {
        val startNanos = System.nanoTime()
        var process: Process? = null
        try {
            process = ProcessBuilder(command)
                .redirectErrorStream(false)
                .start()

            // Close stdin immediately so su/commands never block awaiting interactive input
            runCatching { process.outputStream.close() }

            coroutineScope {
                val outDeferred = async {
                    runCatching { process.inputStream.bufferedReader().use { it.readText() } }
                        .getOrDefault("")
                }
                val errDeferred = async {
                    runCatching { process.errorStream.bufferedReader().use { it.readText() } }
                        .getOrDefault("")
                }
                val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
                val elapsed = (System.nanoTime() - startNanos) / 1_000_000L
                if (!finished) {
                    process.destroyForcibly()
                    outDeferred.cancel()
                    errDeferred.cancel()
                    ShellCommandResult(
                        exitCode = -1,
                        stdout = "",
                        stderr = "Command timed out after ${timeoutMs}ms",
                        timedOut = true,
                        durationMs = elapsed,
                    )
                } else {
                    ShellCommandResult(
                        exitCode = process.exitValue(),
                        stdout = outDeferred.await().trim(),
                        stderr = errDeferred.await().trim(),
                        timedOut = false,
                        durationMs = elapsed,
                    )
                }
            }
        } catch (e: Exception) {
            val elapsed = (System.nanoTime() - startNanos) / 1_000_000L
            ShellCommandResult(
                exitCode = -1,
                stdout = "",
                stderr = e.message ?: e.javaClass.simpleName,
                timedOut = false,
                durationMs = elapsed,
            )
        } finally {
            runCatching { process?.destroy() }
        }
    }
}

/**
 * Manages root detection, authorization requests, shell execution, and provider identification
 * (Magisk, KernelSU, KernelSU Next, APatch, SuperSU).
 *
 * Security invariant: Never interpolates untrusted user input into root commands.
 */
class RootManager(
    private val context: Context,
    private val executor: ShellExecutor = ProcessShellExecutor(),
) {
    private val _rootInfo = MutableStateFlow(RootInfo())
    val rootInfo: StateFlow<RootInfo> = _rootInfo.asStateFlow()

    private val checkMutex = Mutex()
    @Volatile
    private var grantedInCurrentSession = false
    @Volatile
    private var resolvedSuPath: String? = null

    /**
     * Checks whether root is available and verified by executing a real root shell command (`id -u`).
     * Never assumes root solely because a manager app or `su` file exists.
     */
    suspend fun checkRootAccess(): RootInfo = checkMutex.withLock {
        val previous = _rootInfo.value
        _rootInfo.value = previous.copy(
            status = RootStatus.Checking,
            diagnosticMessage = "Verifying root shell execution…",
        )

        val installedManagers = detectInstalledManagerPackages()
        val discoveredSu = findSuBinary()
        val suCandidate = discoveredSu ?: "su"

        val idResult = executor.execute(
            command = listOf(suCandidate, "-c", "id -u; id; id -Z 2>/dev/null"),
            timeoutMs = 15_000L, // Allow time for root manager grant dialog
        )

        val now = System.currentTimeMillis()
        val lines = idResult.stdout.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val uidLine = lines.firstOrNull()
        val idLine = lines.getOrNull(1)
        val contextLine = lines.getOrNull(2)

        val verifiedRoot = idResult.isSuccess &&
            (uidLine == "0" || idLine?.contains("uid=0") == true)

        if (verifiedRoot) {
            grantedInCurrentSession = true
            resolvedSuPath = discoveredSu ?: resolveSuPathWithRoot(suCandidate)
            val (provider, version) = detectRootProviderWithRoot(suCandidate, installedManagers)
            val updated = RootInfo(
                status = RootStatus.Granted,
                provider = provider,
                providerVersion = version,
                suBinaryPath = resolvedSuPath ?: suCandidate,
                uidOutput = idLine ?: "uid=0(root)",
                selinuxContext = contextLine?.takeIf { it.isNotBlank() },
                diagnosticMessage = "Root shell verified as uid=0 via ${provider.displayName}.",
                installedManagers = installedManagers,
                lastCheckedAtMillis = now,
            )
            _rootInfo.value = updated
            return@withLock updated
        }

        // Root command did not succeed: carefully distinguish Revoked vs Denied vs Unavailable
        val combinedErr = "${idResult.stderr} ${idResult.stdout}".lowercase()
        val hasSuEvidence = discoveredSu != null || installedManagers.isNotEmpty() ||
            combinedErr.contains("permission denied") ||
            combinedErr.contains("not allowed") ||
            combinedErr.contains("rejected") ||
            combinedErr.contains("denied")

        val newStatus = when {
            grantedInCurrentSession -> RootStatus.Revoked
            idResult.timedOut && hasSuEvidence -> RootStatus.Denied
            hasSuEvidence -> RootStatus.Denied
            else -> RootStatus.Unavailable
        }

        val hintProvider = inferProviderFromPackages(installedManagers)
        val message = when (newStatus) {
            RootStatus.Revoked ->
                "Root permission was previously granted but is now revoked or rejected. Re-authorize Relay in your root manager."
            RootStatus.Denied -> when {
                idResult.timedOut ->
                    "Root authorization timed out. Open ${hintProvider.displayName.takeIf { hintProvider != RootProvider.None } ?: "your root manager"} and grant superuser access to Relay."
                else ->
                    "Root shell denied (${idResult.stderr.ifBlank { "exit code ${idResult.exitCode}" }}). Grant permission to Relay in your root manager."
            }
            RootStatus.Unavailable ->
                "No working su binary was found on this device. Manual Wireless Debugging mode remains available."
            else -> "Root verification failed."
        }

        val updated = RootInfo(
            status = newStatus,
            provider = hintProvider,
            providerVersion = null,
            suBinaryPath = discoveredSu,
            uidOutput = null,
            selinuxContext = null,
            diagnosticMessage = message,
            installedManagers = installedManagers,
            lastCheckedAtMillis = now,
        )
        _rootInfo.value = updated
        return@withLock updated
    }

    /**
     * Executes a fixed, caller-verified platform command as root.
     * Callers MUST NOT pass unvalidated user input into [command].
     */
    suspend fun executeRootCommand(
        command: String,
        timeoutMs: Long = ShellExecutor.DEFAULT_TIMEOUT_MS,
    ): ShellCommandResult {
        val current = _rootInfo.value
        if (!current.isGranted) {
            return ShellCommandResult(
                exitCode = 13,
                stdout = "",
                stderr = "Root access is not currently granted (${current.status.name}).",
            )
        }

        val su = resolvedSuPath ?: findSuBinary() ?: "su"
        val result = executor.execute(listOf(su, "-c", command), timeoutMs)

        // Detect live revocation mid-session
        val lowerErr = result.stderr.lowercase()
        val looksRevoked = !result.isSuccess && (
            result.exitCode == 13 ||
                result.exitCode == 126 ||
                lowerErr.contains("permission denied") ||
                lowerErr.contains("su: not allowed") ||
                lowerErr.contains("authorization")
            )
        if (looksRevoked && grantedInCurrentSession) {
            val verify = executor.execute(listOf(su, "-c", "id -u"), 4_000L)
            if (!verify.isSuccess || verify.stdout.trim() != "0") {
                _rootInfo.value = _rootInfo.value.copy(
                    status = RootStatus.Revoked,
                    diagnosticMessage = "Root permission was revoked during execution.",
                    lastCheckedAtMillis = System.currentTimeMillis(),
                )
            }
        }
        return result
    }

    /**
     * Runs a read-only non-root command (e.g., `getprop` for world-readable props).
     */
    suspend fun executeUnprivileged(
        command: List<String>,
        timeoutMs: Long = 4_000L,
    ): ShellCommandResult = executor.execute(command, timeoutMs)

    /**
     * Runs detailed diagnostics for Settings -> Root Access Diagnostics.
     */
    suspend fun runDiagnostics(): List<RootDiagnosticCheck> {
        val checks = mutableListOf<RootDiagnosticCheck>()

        val suPath = findSuBinary()
        checks += RootDiagnosticCheck(
            title = "su binary discovery",
            passed = suPath != null,
            detail = suPath ?: "Not found in standard locations (PATH probe used if present)",
        )

        val managers = detectInstalledManagerPackages()
        checks += RootDiagnosticCheck(
            title = "Root manager app",
            passed = managers.isNotEmpty() || _rootInfo.value.isGranted,
            detail = if (managers.isEmpty()) {
                if (_rootInfo.value.isGranted) {
                    "Hidden/renamed manager or kernel-level grant (${_rootInfo.value.provider.displayName})"
                } else {
                    "No known manager package detected"
                }
            } else {
                managers.joinToString(", ")
            },
        )

        val info = checkRootAccess()
        checks += RootDiagnosticCheck(
            title = "Superuser shell verification (id -u)",
            passed = info.isGranted,
            detail = if (info.isGranted) {
                "${info.uidOutput ?: "uid=0"} · ${info.provider.displayName} ${info.providerVersion.orEmpty()}".trim()
            } else {
                info.diagnosticMessage
            },
        )

        if (!info.isGranted) {
            return checks
        }

        val settingsCheck = executeRootCommand("settings get global adb_wifi_enabled", 4_000L)
        checks += RootDiagnosticCheck(
            title = "Settings.Global access",
            passed = settingsCheck.isSuccess,
            detail = if (settingsCheck.isSuccess) {
                "adb_wifi_enabled=${settingsCheck.stdout.ifBlank { "null" }}"
            } else {
                settingsCheck.stderr.ifBlank { "Exit ${settingsCheck.exitCode}" }
            },
        )

        val dumpsysCheck = executeRootCommand("dumpsys adb | head -n 5", 5_000L)
        checks += RootDiagnosticCheck(
            title = "AdbService inspection (dumpsys adb)",
            passed = dumpsysCheck.isSuccess && dumpsysCheck.stdout.isNotBlank(),
            detail = if (dumpsysCheck.isSuccess && dumpsysCheck.stdout.isNotBlank()) {
                "Accessible (${dumpsysCheck.durationMs}ms)"
            } else {
                dumpsysCheck.stderr.ifBlank { "Empty response" }
            },
        )

        val adbdCheck = executeRootCommand("pidof adbd", 4_000L)
        val pid = adbdCheck.stdout.trim().split(Regex("\\s+")).firstOrNull()?.toIntOrNull()
        checks += RootDiagnosticCheck(
            title = "adbd daemon visibility",
            passed = pid != null,
            detail = if (pid != null) {
                "adbd running (PID $pid)"
            } else {
                "adbd is not currently running (starts when USB or Wireless Debugging is enabled)"
            },
        )

        return checks
    }

    private fun findSuBinary(): String? {
        for (path in SU_CANDIDATE_PATHS) {
            val file = File(path)
            if (file.exists() && file.canExecute()) {
                return path
            }
        }
        val envPath = System.getenv("PATH") ?: return null
        for (dir in envPath.split(':')) {
            if (dir.isBlank()) continue
            val candidate = File(dir, "su")
            if (candidate.exists() && candidate.canExecute()) {
                return candidate.absolutePath
            }
        }
        return null
    }

    private suspend fun resolveSuPathWithRoot(suCandidate: String): String? {
        val result = executor.execute(listOf(suCandidate, "-c", "command -v su 2>/dev/null"), 3_000L)
        return result.stdout.lines().firstOrNull()?.trim()?.takeIf { it.startsWith("/") }
    }

    private suspend fun detectRootProviderWithRoot(
        suCandidate: String,
        installedManagers: List<String>,
    ): Pair<RootProvider, String?> {
        val suVersionRes = executor.execute(listOf(suCandidate, "-v"), 3_000L)
        val suVersion = suVersionRes.stdout.trim()
        val lowerSuVersion = suVersion.lowercase()

        // Check KernelSU Next / KernelSU
        if (lowerSuVersion.contains("kernelsu") || lowerSuVersion.contains("ksu")) {
            val ksudRes = executor.execute(
                listOf(suCandidate, "-c", "/data/adb/ksud -V 2>/dev/null || ksud -V 2>/dev/null"),
                3_000L,
            )
            val version = ksudRes.stdout.ifBlank { suVersion }.takeIf { it.isNotBlank() }
            val isNext = installedManagers.any { it.contains("KernelSU Next", ignoreCase = true) } ||
                version?.contains("next", ignoreCase = true) == true
            return (if (isNext) RootProvider.KernelSUNext else RootProvider.KernelSU) to version
        }

        // Check APatch
        if (lowerSuVersion.contains("apatch") || lowerSuVersion.contains("apd")) {
            val apdRes = executor.execute(
                listOf(suCandidate, "-c", "/data/adb/apd -V 2>/dev/null || apd -V 2>/dev/null"),
                3_000L,
            )
            return RootProvider.APatch to apdRes.stdout.ifBlank { suVersion }.takeIf { it.isNotBlank() }
        }

        // Check Magisk
        if (lowerSuVersion.contains("magisk")) {
            val magiskRes = executor.execute(
                listOf(suCandidate, "-c", "magisk -v 2>/dev/null; magisk -V 2>/dev/null"),
                3_000L,
            )
            val version = magiskRes.stdout.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" ")
                .ifBlank { suVersion }
            return RootProvider.Magisk to version.takeIf { it.isNotBlank() }
        }

        // Probe root filesystem markers when su -v is generic
        val markerProbe = executor.execute(
            listOf(
                suCandidate,
                "-c",
                "if [ -e /data/adb/ap/bin/apd ] || [ -d /data/adb/ap ]; then echo APATCH; /data/adb/apd -V 2>/dev/null; " +
                    "elif [ -e /data/adb/ksud ] || [ -d /data/adb/ksu ]; then echo KSU; /data/adb/ksud -V 2>/dev/null; " +
                    "elif [ -d /data/adb/magisk ] || command -v magisk >/dev/null 2>&1; then echo MAGISK; magisk -v 2>/dev/null; " +
                    "else echo GENERIC; fi",
            ),
            4_000L,
        )
        val probeLines = markerProbe.stdout.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val marker = probeLines.firstOrNull()
        val ver = probeLines.drop(1).joinToString(" ").ifBlank { suVersion.takeIf { it.isNotBlank() } }

        return when (marker) {
            "APATCH" -> RootProvider.APatch to ver
            "KSU" -> {
                val isNext = installedManagers.any { it.contains("KernelSU Next", ignoreCase = true) }
                (if (isNext) RootProvider.KernelSUNext else RootProvider.KernelSU) to ver
            }
            "MAGISK" -> RootProvider.Magisk to ver
            else -> {
                if (lowerSuVersion.contains("supersu")) {
                    RootProvider.SuperSU to suVersion.takeIf { it.isNotBlank() }
                } else {
                    val pkgHint = inferProviderFromPackages(installedManagers)
                    (if (pkgHint != RootProvider.None) pkgHint else RootProvider.GenericSu) to
                        suVersion.takeIf { it.isNotBlank() }
                }
            }
        }
    }

    private fun detectInstalledManagerPackages(): List<String> {
        val pm = context.packageManager
        val detected = mutableListOf<String>()
        for ((pkg, label) in KNOWN_ROOT_MANAGERS) {
            val installed = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                true
            }.getOrDefault(false)
            if (installed) {
                detected += label
            }
        }
        return detected
    }

    private fun inferProviderFromPackages(installedManagers: List<String>): RootProvider {
        return when {
            installedManagers.any { it.contains("KernelSU Next", ignoreCase = true) } -> RootProvider.KernelSUNext
            installedManagers.any { it.contains("KernelSU", ignoreCase = true) } -> RootProvider.KernelSU
            installedManagers.any { it.contains("APatch", ignoreCase = true) } -> RootProvider.APatch
            installedManagers.any { it.contains("Magisk", ignoreCase = true) } -> RootProvider.Magisk
            installedManagers.any { it.contains("SuperSU", ignoreCase = true) } -> RootProvider.SuperSU
            else -> RootProvider.None
        }
    }

    companion object {
        private val SU_CANDIDATE_PATHS = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/debug_ramdisk/su",
            "/su/bin/su",
            "/data/adb/ksu/bin/su",
            "/data/adb/ap/bin/su",
            "/vendor/bin/su",
        )

        private val KNOWN_ROOT_MANAGERS = listOf(
            "com.topjohnwu.magisk" to "Magisk",
            "io.github.vvb2060.magisk" to "Magisk Alpha",
            "me.weishu.kernelsu" to "KernelSU",
            "com.rifsxd.ksunext" to "KernelSU Next",
            "me.bmax.apatch" to "APatch",
            "eu.chainfire.supersu" to "SuperSU",
        )
    }
}
