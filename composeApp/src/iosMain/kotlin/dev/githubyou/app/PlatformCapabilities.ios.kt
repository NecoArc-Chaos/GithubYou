package dev.githubyou.app

import dev.githubyou.app.notifications.IosPushFeature

actual val platformCapabilities: PlatformCapabilities = PlatformCapabilities(
    usesIosCopy = true,
    supportsDynamicColor = false,
    supportsDynamicColorToggle = false,
    supportsCustomFonts = false,
    avoidsKeyboardOnSignIn = true,
    supportsOsNotifications = IosPushFeature.isApnsEnabled,
    supportsInAppUpdates = false,
)
