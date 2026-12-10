package com.adamfoerster.meshsync.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberWindowState
import com.adamfoerster.meshsync.app.App
import com.adamfoerster.meshsync.app.di.sharedModules
import com.adamfoerster.meshsync.core.data.di.AppScope
import com.adamfoerster.meshsync.core.data.network.SyncthingEndpoint
import com.adamfoerster.meshsync.core.data.repository.FolderOfferAutoAccepter
import com.adamfoerster.meshsync.core.designsystem.theme.SyncthingTheme
import com.adamfoerster.meshsync.core.domain.preferences.AppInfo
import com.adamfoerster.meshsync.core.domain.preferences.AppPreferences
import com.adamfoerster.meshsync.core.domain.repository.SyncthingCore
import com.adamfoerster.meshsync.desktop.core.CoreMessages
import com.adamfoerster.meshsync.desktop.core.DesktopCoreConfig
import com.adamfoerster.meshsync.desktop.core.DesktopSyncthingCore
import com.adamfoerster.meshsync.desktop.resources.Res
import com.adamfoerster.meshsync.desktop.resources.core_exit
import com.adamfoerster.meshsync.desktop.resources.core_start_timeout
import com.adamfoerster.meshsync.desktop.resources.tray_autostart
import com.adamfoerster.meshsync.desktop.resources.tray_autostart_mac
import com.adamfoerster.meshsync.desktop.resources.tray_open
import com.adamfoerster.meshsync.desktop.resources.tray_pause
import com.adamfoerster.meshsync.desktop.resources.tray_quit
import com.adamfoerster.meshsync.desktop.resources.tray_resume
import com.adamfoerster.meshsync.desktop.resources.tray_status_failed
import com.adamfoerster.meshsync.desktop.resources.tray_status_missing
import com.adamfoerster.meshsync.desktop.resources.tray_status_paused
import com.adamfoerster.meshsync.desktop.resources.tray_status_running
import com.adamfoerster.meshsync.desktop.resources.tray_status_starting
import com.adamfoerster.meshsync.desktop.resources.tray_update_available
import com.adamfoerster.meshsync.desktop.resources.window_title
import com.adamfoerster.meshsync.desktop.update.HttpVersionSource
import com.adamfoerster.meshsync.desktop.update.UpdateAvailableDialog
import com.adamfoerster.meshsync.desktop.update.UpdateChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.koin.core.context.startKoin
import org.koin.dsl.binds
import org.koin.dsl.module
import java.util.Locale
import kotlin.time.Duration.Companion.hours

fun main(args: Array<String>) {
    val os = HostOs.current()
    // Menu bar icon as a template, so macOS paints it like the system icons (black or white).
    if (os == HostOs.MacOs) System.setProperty(MenuBarIcon.TEMPLATE_PROPERTY, "true")
    val dataDir = DesktopPaths.dataDir(os)
    val showRequests = mutableStateOf(0)
    val instance = SingleInstance(dataDir) { showRequests.value += 1 }
    // A second launch just asks the running app to show itself.
    if (!instance.acquire()) return

    val systemLocale = Locale.getDefault()
    val config = DesktopCoreConfig(dataDir)
    val preferences = DesktopAppPreferences(dataDir)
    applyLanguage(preferences.languageTag.value, systemLocale)

    val trayAvailable = isTraySupported
    val startMinimized = Autostart.MINIMIZED_FLAG in args && trayAvailable
    var windowVisible by mutableStateOf(!startMinimized)

    val autostart: Autostart = Autostart.forCurrentOs(os)
    // Not marked as done for development runs (NoAutostart), so the first packaged run still applies it.
    if (autostart !== NoAutostart && !preferences.autostartInitialized) {
        // First run: start at login, which the tray menu lets the user turn off.
        autostart.setEnabled(true)
        preferences.autostartInitialized = true
    }

    // Texts are looked up when the failure happens, so they follow the language chosen in Settings.
    val messages = CoreMessages(
        exited = { code -> runBlocking { getString(Res.string.core_exit, code.toString()) } },
        startTimeout = runBlocking { getString(Res.string.core_start_timeout) },
    )
    // Set from app.version by desktopApp/build.gradle.kts (run and packaged); empty in other launches.
    val appVersion = System.getProperty("meshsync.version").orEmpty()
    val updateChecker = UpdateChecker(HttpVersionSource(), os, appVersion)
    val koin = startKoin {
        modules(
            sharedModules + module {
                single<AppPreferences> { preferences }
                single<AppInfo> { object : AppInfo { override val version: String = appVersion } }
                single { SyncthingEndpoint(config.baseUrl, config.apiKey) }
                single { DesktopSyncthingCore(DesktopPaths.syncthingBinary(os), config, get(AppScope), messages = messages, os = os) } binds
                    arrayOf(SyncthingCore::class)
            },
        )
    }.koin
    val core = koin.get<DesktopSyncthingCore>()
    koin.get<FolderOfferAutoAccepter>().start()

    // If the JVM goes away without the Quit item (logoff, taskkill), still stop the core cleanly.
    Runtime.getRuntime().addShutdownHook(Thread { core.shutdownAndWait() })
    core.startIfWanted()

    val platformActions = DesktopPlatformActions(os)
    // Set by application {} below; macOS menu/Dock events call it from the AppKit thread.
    var quitFromSystem: (() -> Unit)? = null
    if (os == HostOs.MacOs) installMacAppHandlers(onReopen = { windowVisible = true }, onQuit = { quitFromSystem?.invoke() })

    application {
        val scope = rememberCoroutineScope()
        val coreState by core.state.collectAsState()
        val language by preferences.languageTag.collectAsState()
        val themeMode by preferences.themeMode.collectAsState()
        val status = TrayStatus.of(coreState)
        val appIcon: Painter = remember { if (os == HostOs.MacOs) MenuBarIcon() else loadAppIcon() }
        val windowState = rememberWindowState(size = DpSize(1100.dp, 780.dp))
        var autostartOn by remember { mutableStateOf(autostart.isEnabled()) }
        // Newer published version for this OS, and whether its notice is showing (closed until the next launch).
        var availableUpdate by remember { mutableStateOf<String?>(null) }
        var updateNoticeOpen by remember { mutableStateOf(false) }

        fun quit() {
            scope.launch(Dispatchers.IO) {
                core.shutdownAndWait()
                instance.close()
                exitApplication()
            }
        }

        quitFromSystem = ::quit

        LaunchedEffect(Unit) {
            while (true) {
                val latest = withContext(Dispatchers.IO) { updateChecker.check() }
                if (latest != null && latest != availableUpdate) {
                    availableUpdate = latest
                    updateNoticeOpen = true
                }
                delay(UPDATE_CHECK_INTERVAL)
            }
        }

        LaunchedEffect(showRequests.value) {
            if (showRequests.value > 0) windowVisible = true
        }

        if (trayAvailable) {
            val tooltip = stringResource(
                when (status) {
                    TrayStatus.Running -> Res.string.tray_status_running
                    TrayStatus.Starting -> Res.string.tray_status_starting
                    TrayStatus.Paused -> Res.string.tray_status_paused
                    TrayStatus.Failed -> Res.string.tray_status_failed
                    TrayStatus.Missing -> Res.string.tray_status_missing
                },
            )
            Tray(
                icon = appIcon,
                tooltip = tooltip,
                onAction = { windowVisible = true },
                menu = {
                    Item(stringResource(Res.string.tray_open), onClick = { windowVisible = true })
                    availableUpdate?.let { latest ->
                        Item(stringResource(Res.string.tray_update_available, latest), onClick = {
                            windowVisible = true
                            updateNoticeOpen = true
                        })
                    }
                    Item(
                        stringResource(if (status.canPause) Res.string.tray_pause else Res.string.tray_resume),
                        onClick = { if (status.canPause) core.stop() else core.start() },
                    )
                    CheckboxItem(
                        stringResource(if (os == HostOs.MacOs) Res.string.tray_autostart_mac else Res.string.tray_autostart),
                        checked = autostartOn,
                        onCheckedChange = { enabled ->
                            autostart.setEnabled(enabled)
                            autostartOn = enabled
                        },
                    )
                    Separator()
                    Item(stringResource(Res.string.tray_quit), onClick = ::quit)
                },
            )
        }

        // Re-created when the language changes, because Compose resources read the JVM default locale.
        key(language) {
            remember { applyLanguage(language, systemLocale) }
            Window(
                onCloseRequest = { if (trayAvailable) windowVisible = false else quit() },
                visible = windowVisible,
                title = stringResource(Res.string.window_title),
                icon = remember(status) { StatusIcon(status) },
                state = windowState,
            ) {
                val darkTheme = themeMode.isDark(isSystemInDarkTheme())
                App(platformActions, darkTheme)
                val latest = availableUpdate
                if (updateNoticeOpen && latest != null) {
                    SyncthingTheme(darkTheme) {
                        UpdateAvailableDialog(
                            latest,
                            appVersion,
                            onDownload = {
                                platformActions.openUrl(HttpVersionSource.DOWNLOAD_PAGE_URL)
                                updateNoticeOpen = false
                            },
                            onDismiss = { updateNoticeOpen = false },
                        )
                    }
                }
            }
        }
    }
}

/** How often a running app looks for a newer version (it also looks once at startup). */
private val UPDATE_CHECK_INTERVAL = 12.hours

/**
 * macOS: clicking the Dock icon brings the hidden window back, and ⌘Q / Dock › Quit go through [onQuit], which
 * stops the core first, instead of the JVM just exiting.
 */
private fun installMacAppHandlers(onReopen: () -> Unit, onQuit: () -> Unit) {
    if (!java.awt.Desktop.isDesktopSupported()) return
    val desktop = java.awt.Desktop.getDesktop()
    runCatching { desktop.addAppEventListener(java.awt.desktop.AppReopenedListener { onReopen() }) }
    runCatching {
        desktop.setQuitHandler { _, response ->
            // The core is stopped and the app exits from onQuit; tell AppKit not to kill the JVM meanwhile.
            response.cancelQuit()
            onQuit()
        }
    }
}

/**
 * The app icon shown in the tray. Status is no longer drawn into it; the tooltip spells it out instead,
 * so it never depends on the icon's colour. The macOS menu bar uses the vector [MenuBarIcon] instead.
 * The tray shrinks the 512 px image to a few dozen pixels, so it is filtered with [FilterQuality.High].
 */
private fun loadAppIcon(): BitmapPainter {
    val stream = checkNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream("app-icon.png")) {
        "app-icon.png missing from desktopApp resources"
    }
    val image = stream.use { javax.imageio.ImageIO.read(it) }
    return BitmapPainter(image.toComposeImageBitmap(), filterQuality = FilterQuality.High)
}

/** Sets the JVM default locale, which Compose resources use; null follows the system language. */
private fun applyLanguage(tag: String?, systemLocale: Locale) {
    Locale.setDefault(if (tag == null) systemLocale else Locale.forLanguageTag(tag))
}
