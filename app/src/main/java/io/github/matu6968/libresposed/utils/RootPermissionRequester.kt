package io.github.matu6968.libresposed.utils

import io.github.matu6968.libresposed.BuildConfig
import com.topjohnwu.superuser.Shell

object RootPermissionRequester {
    private var hasRequested = false

    init {
        Shell.enableVerboseLogging = BuildConfig.DEBUG
    }

    fun requestRootAccess() {
        if (hasRequested) {
            return
        }

        hasRequested = true
        Shell.getShell { _ -> }
    }
}
