package com.hollow.app.isolation.model

/**
 * Per-app system hiding surface bitmask (ported & adapted from HFW's HideScope).
 * Allows fine-grained control over every Android framework entry point where a hidden app can leak.
 */
object HideScope {
    const val LAUNCHER = 1 shl 0
    const val SUGGESTIONS = 1 shl 1
    const val SHORTCUT_CONFIGS = 1 shl 2
    const val SHORTCUTS = 1 shl 3
    const val INTENT_CHOOSER = 1 shl 4
    const val SHARE_TARGETS = 1 shl 5
    const val WIDGETS = 1 shl 6
    const val NOTIFICATIONS = 1 shl 7
    const val SEARCH = 1 shl 8

    const val ALL = LAUNCHER or
        SUGGESTIONS or
        SHORTCUT_CONFIGS or
        SHORTCUTS or
        INTENT_CHOOSER or
        SHARE_TARGETS or
        WIDGETS or
        NOTIFICATIONS or
        SEARCH

    /** Default surfaces hidden whenever an app is marked Hidden Completely. */
    const val DEFAULT_HIDDEN_MASK = LAUNCHER or
        SUGGESTIONS or
        SEARCH or
        SHORTCUT_CONFIGS or
        SHORTCUTS or
        WIDGETS or
        NOTIFICATIONS

    data class ScopeDescriptor(
        val bit: Int,
        val title: String,
        val summary: String
    )

    val allDescriptors: List<ScopeDescriptor> = listOf(
        ScopeDescriptor(
            bit = LAUNCHER,
            title = "Launcher & Drawer",
            summary = "Hide app icon and activities from all home launchers"
        ),
        ScopeDescriptor(
            bit = SUGGESTIONS,
            title = "App Suggestions",
            summary = "Exclude from launcher dock and smart prediction rows"
        ),
        ScopeDescriptor(
            bit = SEARCH,
            title = "System Search",
            summary = "Hide from Settings Search, Global Search & Finder"
        ),
        ScopeDescriptor(
            bit = SHORTCUTS,
            title = "App Shortcuts",
            summary = "Strip pinned and dynamic shortcuts from launchers"
        ),
        ScopeDescriptor(
            bit = SHORTCUT_CONFIGS,
            title = "Shortcut Pickers",
            summary = "Hide activity entries when adding launcher shortcuts"
        ),
        ScopeDescriptor(
            bit = WIDGETS,
            title = "Widgets",
            summary = "Remove app widgets from home screen widget picker"
        ),
        ScopeDescriptor(
            bit = NOTIFICATIONS,
            title = "Notifications",
            summary = "Drop regular alerts & hide FGS notifications safely"
        ),
        ScopeDescriptor(
            bit = INTENT_CHOOSER,
            title = "Open With Chooser",
            summary = "Remove from implicit link & file handler chooser dialogs"
        ),
        ScopeDescriptor(
            bit = SHARE_TARGETS,
            title = "Share Sheet",
            summary = "Hide direct share targets from the system share sheet"
        )
    )

    fun hasScope(mask: Int, scope: Int): Boolean = (mask and scope) != 0

    fun withScope(mask: Int, scope: Int, enabled: Boolean): Int =
        if (enabled) mask or scope else mask and scope.inv()

    fun countEnabled(mask: Int): Int = Integer.bitCount(mask and ALL)
}
