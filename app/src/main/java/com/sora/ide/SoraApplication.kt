package com.sora.ide

import android.app.Application
import android.os.Build

class SoraApplication : Application() {
    lateinit var settingsRepository: SettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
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
