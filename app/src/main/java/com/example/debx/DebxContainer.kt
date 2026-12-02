package com.example.debx

import android.content.Context
import com.example.debx.core.data.DebxSettingsRepository
import com.example.debx.core.display.DebxDisplayManager
import com.example.debx.core.distro.DebxDistroManager
import com.example.debx.core.pkg.DebxPackageManager
import com.example.debx.core.runtime.DebxBootstrap
import com.example.debx.core.runtime.DebxCommandRouter
import com.example.debx.core.runtime.DebxEnvironmentPaths
import com.example.debx.core.runtime.DebxProcessManager
import com.example.debx.core.security.DebxDatabase
import com.example.debx.core.security.DefaultXenusPermissionProvider
import com.example.debx.core.security.XenusPermissionProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class DebxContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: DebxDatabase = DebxDatabase.getInstance(appContext)
    val paths: DebxEnvironmentPaths = DebxEnvironmentPaths(appContext)
    val bootstrap: DebxBootstrap = DebxBootstrap(paths)
    val settingsRepository: DebxSettingsRepository = DebxSettingsRepository(appContext)

    val xenusProvider: XenusPermissionProvider = DefaultXenusPermissionProvider(
        context = appContext,
        policyDao = database.xenusPolicyDao(),
        auditLogDao = database.auditLogDao()
    )

    val processManager: DebxProcessManager = DebxProcessManager(
        paths = paths,
        bootstrap = bootstrap,
        xenusProvider = xenusProvider,
        appScope = appScope
    )

    val packageManager: DebxPackageManager = DebxPackageManager(
        paths = paths,
        bootstrap = bootstrap,
        packageDao = database.packageDao(),
        xenusProvider = xenusProvider
    )

    val distroManager: DebxDistroManager = DebxDistroManager(
        context = appContext,
        paths = paths,
        bootstrap = bootstrap,
        distroDao = database.distroDao(),
        xenusProvider = xenusProvider
    )

    val displayManager: DebxDisplayManager = DebxDisplayManager(
        paths = paths,
        xenusProvider = xenusProvider
    )

    val commandRouter: DebxCommandRouter = DebxCommandRouter(
        paths = paths,
        bootstrap = bootstrap,
        processManager = processManager,
        packageManager = packageManager,
        distroManager = distroManager,
        displayManager = displayManager,
        xenusProvider = xenusProvider
    )
}
