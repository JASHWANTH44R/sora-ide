package com.sora.ide

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Build

class SoraApplication : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        pruneTempCache(maxAgeMs = 12L * 60L * 60L * 1000L)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            pruneTempCache(maxAgeMs = 60L * 60L * 1000L)
            if (NativeCore.isLoaded) {
                runCatching { NativeCore.lspStop() }
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        pruneTempCache(maxAgeMs = 0L)
        if (NativeCore.isLoaded) {
            runCatching { NativeCore.lspStop() }
        }
    }

    private fun pruneTempCache(maxAgeMs: Long) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        runCatching {
            cacheDir.listFiles()?.forEach { f ->
                val isTemp = f.name.startsWith("agent_att_") || f.name.startsWith("skill_import_")
                if (isTemp && f.isFile && (maxAgeMs == 0L || f.lastModified() < cutoff)) {
                    f.delete()
                }
            }
        }
    }

    fun initializeNativeCore(): InitResult {
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        return NativeCore.init(
            filesDir = filesDir.absolutePath,
            cacheDir = cacheDir.absolutePath,
            nativeLibDir = applicationInfo.nativeLibraryDir,
            abi = abi,
            is64Bit = is64Bit,
            androidSdk = Build.VERSION.SDK_INT,
            appVersion = BuildConfig.VERSION_NAME,
        )
    }
}
