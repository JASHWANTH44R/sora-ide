package com.sora.ide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreModelsTest {
    @Test
    fun parsesInitResultSuccessAndFailure() {
        val okJson = """
            {
              "ok": true,
              "core_version": "0.2.0",
              "app_version": "0.2.0",
              "android_sdk": 36,
              "linux_ready": true,
              "capabilities": {
                "abi": "arm64-v8a",
                "is_64bit": true,
                "ubuntu_arch": "arm64",
                "full_toolchain_supported": true,
                "unsupported_items": [],
                "summary": "arm64-v8a (64-bit)"
              }
            }
        """.trimIndent()
        val ok = NativeCore.parseInitResult(okJson)
        assertTrue(ok.ok)
        assertEquals("0.2.0", ok.coreVersion)
        assertTrue(ok.linuxReady)
        assertEquals("arm64", ok.capabilities?.ubuntuArch)

        val err = NativeCore.parseInitResult("""{"ok":false,"error":"init failed"}""")
        assertFalse(err.ok)
        assertEquals("init failed", err.error)
    }

    @Test
    fun parsesLinuxSnapshotWithChecksAndNetworkReport() {
        val json = """
            {
              "busy": false,
              "ready": true,
              "installed_archive": "ubuntu-base-24.04.5-base-arm64.tar.gz",
              "phase": "ready",
              "status_message": "Ubuntu 24.04 is ready.",
              "progress": 1.0,
              "bytes_downloaded": 29936675,
              "total_bytes": 29936675,
              "bytes_per_sec": 5000000,
              "files_extracted": 4200,
              "output": "ok",
              "error": null,
              "recovery_hint": null,
              "checks": [{"name":"Ubuntu release","passed":true,"detail":"Ubuntu 24.04.5 LTS"}],
              "network_report": {
                "all_ok": true,
                "items": [{"name":"CDN","url":"https://cdimage.ubuntu.com","ok":true,"latency_ms":120,"detail":"HTTP 200"}],
                "recovery_hint": null
              }
            }
        """.trimIndent()
        val snap = NativeCore.parseLinuxSnapshot(json)
        assertTrue(snap.ready)
        assertEquals(4200L, snap.filesExtracted)
        assertEquals(1, snap.checks.size)
        assertTrue(snap.checks[0].passed)
        assertEquals(true, snap.networkReport?.allOk)
    }

    @Test
    fun appSettingsRoundTripsJson() {
        val original = AppSettings(
            onboarded = true,
            themeMode = "dark",
            trueBlack = true,
            accent = "violet",
            corners = "round",
            textScale = 1.15f,
            animations = "reduced",
            predictiveBack = false,
            apkDialogStyle = "hero",
            terminalFontSp = 16,
            terminalScheme = "dracula",
            fastProot = true,
        )
        val restored = AppSettings.fromJson(original.toJson())
        assertEquals(original, restored)
    }

    @Test
    fun formatsBytesReadable() {
        assertEquals("512 B", ShareUtils.formatBytes(512))
        assertEquals("2.0 KB", ShareUtils.formatBytes(2048))
        assertEquals("1.5 MB", ShareUtils.formatBytes((1.5 * 1024 * 1024).toLong()))
    }
}
