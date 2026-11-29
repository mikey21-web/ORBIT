package com.orbit.assistant.cap.phone.setup

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkRequest
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.util.Log
import com.orbit.assistant.core.device.adb.AdbConnectPort
import com.orbit.assistant.core.device.adb.AdbConnection
import com.orbit.assistant.core.device.adb.ConnectCandidates
import com.orbit.assistant.core.device.adb.AdbPairing
import com.orbit.assistant.core.device.adb.AdbServiceTypes
import com.orbit.assistant.core.device.adb.AdbTls
import com.orbit.assistant.core.device.adb.LocalPortScan
import com.orbit.assistant.core.device.adb.NioPortScanner
import com.orbit.assistant.core.device.adb.PortCache
import com.orbit.assistant.core.device.shell.BuiltinShellEngine
import com.orbit.assistant.core.device.shell.BuiltinShellFailure
import com.orbit.assistant.core.device.shell.BuiltinShellPlatform
import com.orbit.assistant.core.device.shell.HelperHandoff
import com.orbit.assistant.core.device.shell.PermissionCommands
import com.orbit.assistant.core.device.shell.RecoveryCapability
import com.orbit.assistant.core.device.shell.RecoveryConsent
import com.orbit.assistant.core.device.shell.WirelessDebuggingAutoOn
import com.orbit.assistant.core.device.shell.ShellCommandRunner
import com.orbit.assistant.core.device.shell.ShellTransport
import com.orbit.assistant.core.device.shell.ShizukuPlatformState
import com.orbit.assistant.core.device.shell.SuAnswer
import com.orbit.assistant.core.device.shell.SuProbe
import com.orbit.assistant.cap.phone.shell.HelperHub
import com.orbit.assistant.cap.phone.shell.adb.AndroidAdb
import com.orbit.assistant.cap.phone.shell.adb.NsdAdbServiceFinder
import com.orbit.assistant.settings.OrbitPause
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicReference

/**
 * \u5185\u7f6e\u52a9\u624b\u7684\u771f\u5b9e\u73b0:\u914d\u5bf9\u3001\u7ecf\u672c\u673a adbd \u6216 su \u8d77\u52a9\u624b\u3001\u770b\u95e8\u72d7\u3002\u7531 [com.orbit.assistant.cap.phone.PhoneServices] \u5efa\u4e00\u4efd,
 * App \u542f\u52a8\u65f6\u7531 [start] \u5f00\u59cb\u770b\u7740\u52a9\u624b;[hub] \u662f\u52a9\u624b\u4ea4\u6765 Binder \u7684\u843d\u70b9;[consent] \u662f\u7528\u6237\u5bf9\u90a3\u51e0\u9879\u80fd\u529b\u7684\u9009\u62e9(\u300c\u81ea\u52a8\u6253\u5f00\u65e0\u7ebf\u8c03\u8bd5\u300d\u770b\u5b83)\u3002
 */
class BuiltinShellManager(context: Context, private val hub: HelperHub, private val consent: () -> RecoveryConsent) {
    private val app = context.applicationContext
    private var started = false

    private val _scanningPorts = MutableStateFlow(false)
    /** \u6b63\u5728\u626b\u672c\u673a\u627e\u65e0\u7ebf\u8c03\u8bd5\u7aef\u53e3(\u5f15\u5bfc\u9875\u663e\u793a\u300c\u6b63\u5728\u672c\u673a\u67e5\u627e…\u300d)\u3002 */
    val scanningPorts: StateFlow<Boolean> = _scanningPorts.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** \u5df2 root \u7684\u624b\u673a\u4e0a\u300c\u7528 root \u542f\u52a8\u624b\u673a\u52a9\u624b\u300d\u300c\u5141\u8bb8 Orbit \u6267\u884c root \u547d\u4ee4\u300d\u4e24\u4e2a\u5f00\u5173;\u53d8\u4e86\u5c31\u8ba9\u770b\u95e8\u72d7\u6309\u65b0\u7684\u60c5\u51b5\u518d\u8bd5\u3002 */
    val root = RootControl(app, scope) { engine.rootChanged() }

    /** Shizuku \u5b98\u65b9 API \u901a\u9053:\u68c0\u67e5\u5b89\u88c5/\u8fd0\u884c/\u6388\u6743\u5e76\u7ed1\u5b9a UserService\u3002 */
    val shizuku = ShizukuController(app, hub, scope) { engine.shizukuChanged() }

    private val _transport = MutableStateFlow(
        ShellTransport.parse(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TRANSPORT, null)),
    )
    val transport: StateFlow<ShellTransport> = _transport.asStateFlow()

    private val platform: AndroidPlatform by lazy {
        AndroidPlatform(
            app, hub, root, shizuku, scope,
            { _transport.value = it },
            { lastConnectCandidates = it },
            { _scanningPorts.value = it },
            { lastHelperLaunchStage = it },
        )
    }

    /** \u6700\u8fd1\u4e00\u6b21\u627e\u8fde\u63a5\u7aef\u53e3\u65f6\u5404\u6765\u6e90\u7ed9\u4e86\u51e0\u4e2a\u5019\u9009(\u8bca\u65ad\u4fe1\u606f\u7528);\u8fd9\u6b21\u8fdb\u7a0b\u91cc\u8fd8\u6ca1\u8fde\u8fc7\u4e3a null\u3002 */
    @Volatile var lastConnectCandidates: ConnectCandidates? = null
        private set

    /** \u6700\u8fd1\u4e00\u6b21\u542f\u52a8\u52a9\u624b\u8d70\u5230\u7684\u786e\u5b9a\u9636\u6bb5;\u4e0d\u5305\u542b\u53e3\u4ee4\u3001\u5730\u5740\u3001\u547d\u4ee4\u884c\u6216\u5f02\u5e38\u539f\u6587\u3002 */
    @Volatile var lastHelperLaunchStage: String? = null
        private set

    /** \u8981\u8d77\u52a9\u624b\u65f6\u66ff\u7528\u6237\u6253\u5f00\u65e0\u7ebf\u8c03\u8bd5:\u53ea\u7531 App \u81ea\u5df1\u5199\u7cfb\u7edf\u8bbe\u7f6e(\u8981\u8d77\u52a9\u624b\u65f6\u6ca1\u6709\u522b\u7684\u8fde\u63a5\u53ef\u7528)\u3002 */
    val wirelessAutoOn: WirelessDebuggingAutoOn by lazy {
        WirelessDebuggingAutoOn(
            wants = { consent().wants(RecoveryCapability.AutoWirelessDebugging) },
            canWrite = { app.checkSelfPermission(PermissionCommands.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED },
            read = platform::wirelessDebugging,
            write = { DeveloperSettings.turnOnWirelessDebugging(app.contentResolver) },
            writeOff = { DeveloperSettings.turnOffWirelessDebugging(app.contentResolver) },
        )
    }

    /** \u914d\u5bf9\u5ba2\u6237\u7aef + \u770b\u95e8\u72d7\u3002 */
    val engine: BuiltinShellEngine by lazy {
        BuiltinShellEngine(
            platform, hub.shell, scope, Dispatchers.IO, autoOn = wirelessAutoOn,
            pausedFlag = OrbitPause.get(app)::paused,
        )
    }

    /**
     * \u6062\u590d\u548c\u6388\u6743\u5f00\u5173\u7528:\u52a9\u624b\u5728\u5c31\u7ecf\u5b83\u8dd1(\u7535\u8111\u7ecf USB \u8d77\u7684\u52a9\u624b\u6ca1\u6709\u914d\u5bf9\u7684\u8fde\u63a5\u4e5f\u80fd\u7528);
     * \u4e0d\u5728\u624d\u6bcf\u6761\u547d\u4ee4\u5355\u72ec\u8fde\u4e00\u6b21\u5df2\u914d\u5bf9\u7684 adbd,\u8dd1\u5b8c\u5c31\u65ad\u3002
     */
    val commandRunner = ShellCommandRunner { command ->
        withContext(Dispatchers.IO) {
            if (hub.shell.value == null && engine.shizukuStart) {
                engine.need()
                withTimeoutOrNull(SHIZUKU_COMMAND_WAIT_MS) { hub.shell.first { it != null } }
            }
            val running = hub.shell.value
            if (running != null) {
                running.runCommand(command)?.getString("output").orEmpty()
            } else if (engine.transport == ShellTransport.Shizuku) {
                throw IOException("Shizuku helper is not running")
            } else {
                platform.connect().use { it.exec(command).readText() }
            }
        }
    }

    /** \u300c\u7528\u7535\u8111\u542f\u52a8\u300d\u7684\u811a\u672c:\u8ddf\u7740\u52a9\u624b\u5728\u4e0d\u5728\u91cd\u5199\u3002 */
    val usbScript = UsbStartScript(app, hub)

    /** \u6709\u4eba\u8981\u7528\u52a9\u624b\u5374\u6ca1\u6709:\u770b\u95e8\u72d7\u8d77\u4e00\u4e2a(\u914d\u5bf9\u8fc7\u624d\u884c),\u811a\u672c\u4e5f\u5907\u597d\u7ed9\u7535\u8111\u7528\u3002 */
    fun need() {
        engine.need()
        usbScript.refresh()
    }

    /** \u5237\u65b0 Shizuku \u72b6\u6001;\u82e5\u6709\u53d8\u5316\u7acb\u5373\u901a\u77e5\u5f15\u64ce\u3002 */
    fun refreshShizuku(): ShizukuPlatformState {
        val before = shizuku.state.value
        val after = shizuku.refresh()
        if (after != before) engine.shizukuChanged()
        return after
    }

    /** \u5728\u540e\u53f0\u7ebf\u7a0b\u5237\u65b0 Shizuku \u72b6\u6001;\u82e5\u6709\u53d8\u5316\u7acb\u5373\u901a\u77e5\u5f15\u64ce\u3002 */
    fun refreshShizukuAsync() {
        scope.launch(Dispatchers.IO) { refreshShizuku() }
    }

    /** \u7528\u6237\u5728\u5f15\u5bfc\u9875\u586b\u4e86\u65e0\u7ebf\u8c03\u8bd5\u7684\u7aef\u53e3:\u4e0b\u4e00\u6b21\u8fde\u63a5\u5e26\u4e0a\u5b83(\u53ea\u7528\u8fd9\u4e00\u6b21,\u8fde\u4e0a\u4e86\u5c31\u8bb0\u4f5c\u7f13\u5b58),\u7136\u540e\u91cd\u8bd5\u3002 */
    suspend fun connectWithPort(port: Int) {
        platform.manualPort.set(port)
        engine.retry()
    }

    @Synchronized
    fun start() {
        if (started || Build.VERSION.SDK_INT < MIN_SDK) return
        started = true
        usbScript.start()
        root.refresh()
        refreshShizukuAsync()
        val e = engine
        // \u65e0\u7ebf\u8c03\u8bd5\u4e00\u6253\u5f00\u5c31\u8bd5\u7740\u8fde\u56de\u53bb;\u5173\u6389\u65f6\u72b6\u6001\u9a6c\u4e0a\u53d8\u6210\u300c\u65e0\u7ebf\u8c03\u8bd5\u5df2\u5173\u300d
        app.contentResolver.registerContentObserver(
            DeveloperSettings.wirelessDebuggingUri, false,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = e.wirelessDebuggingChanged()
            },
        )
        // \u5361\u5728\u300c\u6ca1\u6709 Wi-Fi\u300d\u6216\u65e0\u7ebf\u8c03\u8bd5\u5173\u7740\u65f6,\u4e00\u8fde\u4e0a\u4efb\u610f Wi-Fi(\u4e0d\u7528\u80fd\u4e0a\u7f51)\u5c31\u518d\u8bd5
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build(),
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = e.wifiAvailable()
                },
            )
        }
        e.start()
        shizuku.start(refreshNow = false)
    }

    private class AndroidPlatform(
        private val app: Context,
        private val hub: HelperHub,
        private val root: RootControl,
        private val shizuku: ShizukuController,
        private val scope: CoroutineScope,
        private val onTransportChanged: (ShellTransport) -> Unit,
        private val candidates: (ConnectCandidates) -> Unit,
        private val scanning: (Boolean) -> Unit,
        private val launchStage: (String) -> Unit,
    ) : BuiltinShellPlatform {
        /** \u7528\u6237\u586b\u7684\u7aef\u53e3,\u4e0b\u4e00\u6b21\u8fde\u63a5\u53d6\u8d70\u3002 */
        val manualPort = AtomicReference<Int?>(null)
        private val scan = LocalPortScan(NioPortScanner(), ::localHosts, { LocalPortScan.parseRange(portRangeText()) })
        private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        private val finder = NsdAdbServiceFinder(app)
        private val portCache = object : PortCache {
            override fun load() = prefs.getInt("port", 0).takeIf { it > 0 }
            override fun save(port: Int) { prefs.edit().putInt("port", port).apply() }
        }

        override fun paired() = Build.VERSION.SDK_INT >= MIN_SDK && prefs.getBoolean("paired", false)

        override fun setPaired(paired: Boolean) {
            prefs.edit().putBoolean("paired", paired).apply()
        }

        override fun rootStart() = root.rootStart()

        override fun setRootAnswer(answer: SuAnswer?) = root.setStartAnswer(answer)

        override fun requestRootStart(): Boolean {
            root.requestStart()
            return true
        }

        override fun transport(): ShellTransport =
            ShellTransport.parse(prefs.getString(KEY_TRANSPORT, null))

        override fun setTransport(transport: ShellTransport) {
            prefs.edit().putString(KEY_TRANSPORT, transport.name).apply()
            onTransportChanged(transport)
        }

        override fun shizukuState(): ShizukuPlatformState = shizuku.state.value

        override suspend fun launchHelperViaShizuku(): BuiltinShellFailure? = shizuku.launchHelper()

        /**
         * \u7ecf su \u4ee5 shell \u8eab\u4efd\u8d77\u540c\u4e00\u4e2a\u52a9\u624b:`su 2000 -c '<id -u; \u548c\u65e0\u7ebf\u8c03\u8bd5\u540c\u6837\u7684\u547d\u4ee4>'`\u3002\u5148\u8bfb\u5230 2000(su \u7b54\u5e94\u4e86\u3001\u4e5f\u5207\u5230\u4e86 shell)
         * \u624d\u628a\u53e3\u4ee4\u5199\u8fdb\u6807\u51c6\u8f93\u5165;\u4ea4\u63a5\u6838\u5bf9\u548c\u65e0\u7ebf\u8c03\u8bd5\u8d77\u7684\u5b8c\u5168\u4e00\u6837(shell \u8eab\u4efd\u3001APK\u3001\u53e3\u4ee4\u3001\u7b7e\u540d\u6307\u7eb9)\u3002
         * \u4ea4\u63a5\u5230\u4e86(\u6216\u8d85\u65f6)\u518d\u5173\u6807\u51c6\u8f93\u5165,sh \u8bfb\u5230\u7ed3\u5c3e\u5c31\u9000\u51fa;\u52a9\u624b\u5728 setsid \u53e6\u8d77\u7684\u4f1a\u8bdd\u91cc,\u4e0d\u53d7\u5f71\u54cd\u3002
         */
        override suspend fun launchHelperAsRoot(): SuAnswer? {
            val su = RootShell.su() ?: return null.also { root.suGone() }
            val command = HelperHandoff.rootCommand(app.applicationInfo.sourceDir, app.packageName, Process.myUid(), ownCertPin(app))
            val p = RootShell.start(SuProbe.shellArgs(su, command))
            val before = hub.shell.value
            try {
                val uid = try {
                    runInterruptible { RootShell.readUid(p, ROOT_ASK_MS) }
                } catch (e: TimeoutException) {
                    return SuAnswer.NoAnswer
                } catch (e: ExecutionException) {
                    return SuAnswer.Denied
                }
                when (uid) {
                    null -> return SuAnswer.Denied
                    HelperHandoff.SHELL_UID -> Unit
                    else -> return SuAnswer.WrongUid
                }
                p.outputStream.apply {
                    write(HelperHandoff.stdinLine(hub.issueLaunchNonce()))
                    flush()
                }
                withTimeoutOrNull(HANDOFF_WAIT_MS) { hub.shell.first { s -> s != null && s !== before } }
                return SuAnswer.Granted
            } finally {
                runCatching { p.outputStream.close() }
                if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroy()
            }
        }

        override fun usbStarted() = prefs.getBoolean("usbStarted", false)

        override fun setUsbStarted(on: Boolean) {
            prefs.edit().putBoolean("usbStarted", on).apply()
        }

        // \u8fd9\u4e00\u9879\u6ca1\u5199\u8fc7\u65f6\u8bfb\u51fa null:\u770b\u4e0d\u6e05\u5c31\u4e0d\u62e6\u7740
        override fun wirelessDebugging(): Boolean? =
            Settings.Global.getString(app.contentResolver, DeveloperSettings.ADB_WIFI_ENABLED)?.let { it == "1" }

        override fun wifiConnected(): Boolean = runCatching {
            val cm = app.getSystemService(ConnectivityManager::class.java)
            @Suppress("DEPRECATION")
            cm.allNetworks.any { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
        }.getOrDefault(true)

        override suspend fun findPairingPort(timeoutMs: Long): Int? =
            finder.findPorts(AdbServiceTypes.PAIRING, timeoutMs).firstOrNull()
                .also { Log.i(PAIRING_TAG, if (it != null) "found the pairing window on port $it" else "no pairing window within $timeoutMs ms") }

        override fun pair(port: Int, code: String) {
            AdbPairing(AndroidAdb.tls(AndroidAdb.pairingIdentity(app))).pair(LOCALHOST, port, code)
        }

        override suspend fun launchHelper() {
            launchStage("preparing")
            val tls = AndroidAdb.tls(AndroidAdb.identity(app))
            // \u52a9\u624b\u6bcf\u6b21\u4ea4\u63a5\u524d\u90fd\u6838\u5bf9 Orbit \u7684\u7b7e\u540d
            val command = HelperHandoff.command(app.applicationInfo.sourceDir, app.packageName, Process.myUid(), ownCertPin(app))
            launchStage("adb_connecting")
            val connection = connect(tls)
            launchStage("adb_connected")
            // \u6d41\u5f00\u7740 sh \u5c31\u4e00\u76f4\u7b49;\u4ea4\u63a5\u5230\u4e86(\u6216\u8d85\u65f6)\u518d\u5173,\u4ea4\u63a5\u7ed3\u679c\u4ecd\u7531\u5f15\u64ce\u4ece HelperHub \u5224\u65ad
            val before = hub.shell.value
            connection.use {
                val stream = it.exec(command)
                launchStage("exec_opened")
                stream.write(HelperHandoff.stdinLine(hub.issueLaunchNonce()))
                launchStage("launch_nonce_written")
                val handedOff = withTimeoutOrNull(HANDOFF_WAIT_MS) { hub.shell.first { s -> s != null && s !== before } }
                launchStage(if (handedOff != null) "handoff_received" else "handoff_timeout")
            }
        }

        suspend fun connect(tls: AdbTls = AndroidAdb.tls(AndroidAdb.identity(app))): AdbConnection =
            AdbConnectPort(
                ::tlsPort, finder, portCache, report = candidates, scan = scan, manual = { manualPort.getAndSet(null) }, scanning = scanning,
            ).connect { host, port -> AdbConnection.open(host, port, tls) }

        /** \u626b\u7aef\u53e3\u65f6\u53ea\u626b\u672c\u673a\u81ea\u5df1:127.0.0.1 \u548c Wi-Fi \u4e0a\u7684 IPv4 \u5730\u5740\u3002 */
        private fun localHosts(): List<String> = listOf(LOCALHOST) + runCatching {
            val cm = app.getSystemService(ConnectivityManager::class.java)
            @Suppress("DEPRECATION")
            cm.allNetworks.filter { cm.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true }
                .flatMap { cm.getLinkProperties(it)?.linkAddresses.orEmpty() }
                .mapNotNull { (it.address as? Inet4Address)?.hostAddress }
        }.getOrDefault(emptyList())

        /** \u7cfb\u7edf\u5206\u914d\u4e34\u65f6\u7aef\u53e3\u7684\u8303\u56f4;\u6709\u7684\u7cfb\u7edf\u4e0d\u8ba9 App \u8bfb,\u8bfb\u4e0d\u5230\u5c31\u626b\u9ed8\u8ba4\u7684\u4e00\u6bb5\u3002 */
        private fun portRangeText(): String? = runCatching { File(PORT_RANGE_FILE).readText() }.getOrNull()

        override fun stopHelper() {
            val remaining = hub.shell.value
            hub.detachShizuku(remaining)
            val unbind = shizuku.prepareStop()
            if (unbind || remaining != null) {
                scope.launch(Dispatchers.IO) {
                    if (unbind) shizuku.unbindService()
                    // destroy \u4f1a\u8ba9\u52a9\u624b\u8fdb\u7a0b\u5f53\u573a\u9000\u51fa,\u8fd9\u4e00\u8c03\u7528\u591a\u534a\u4ee5 DeadObjectException \u7ed3\u675f
                    if (remaining != null) runCatching { remaining.destroy() }
                }
            }
        }

        override fun forget() {
            root.turnOffStart()
            hub.forget()
            AndroidAdb.forget(app)
            prefs.edit().remove("port").apply()
        }

        @SuppressLint("PrivateApi")
        private fun tlsPort(): Int? = runCatching {
            Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
                .invoke(null, TLS_PORT_PROPERTY) as String?
        }.getOrNull()?.trim()?.toIntOrNull()
    }

    companion object {
        /** \u5185\u7f6e\u52a9\u624b\u4ece\u5b89\u5353 12 \u8d77\u542f\u7528;\u65e7\u7cfb\u7edf\u4f7f\u7528\u4e0d\u5e26\u8f83\u65b0\u5c4f\u5e55\u6807\u5fd7\u7684\u517c\u5bb9\u8def\u5f84\u3002 */
        const val MIN_SDK = Build.VERSION_CODES.S
        private const val PREFS = "builtin_shell"
        private const val KEY_TRANSPORT = "transport"
        private const val SHIZUKU_COMMAND_WAIT_MS = 5_000L
        /** \u548c\u914d\u5bf9\u5176\u4f59\u51e0\u5904(PairingCoordinator\u3001PairingCodeReader)\u7528\u540c\u4e00\u4e2a,\u6309\u5b83\u4e00\u6761\u547d\u4ee4\u5c31\u80fd\u770b\u5b8c\u914d\u5bf9\u7ecf\u8fc7\u3002 */
        private const val PAIRING_TAG = "OrbitPairing"
        /** \u5b89\u5353\u539f\u7248 adbd \u628a\u65e0\u7ebf\u8c03\u8bd5\u7684\u8fde\u63a5\u7aef\u53e3\u5199\u5728\u8fd9\u4e2a\u7cfb\u7edf\u5c5e\u6027\u91cc;\u8bfb\u4e0d\u5230\u65f6\u9760\u7f13\u5b58\u3001mDNS\u3001\u626b\u672c\u673a\u7aef\u53e3\u548c\u7528\u6237\u586b\u7684\u7aef\u53e3\u3002 */
        private const val TLS_PORT_PROPERTY = "service.adb.tls.port"
        private const val LOCALHOST = AdbConnectPort.LOCALHOST
        private const val PORT_RANGE_FILE = "/proc/sys/net/ipv4/ip_local_port_range"
        private const val HANDOFF_WAIT_MS = 15_000L
        /** \u770b\u95e8\u72d7\u7ecf su \u8d77\u52a9\u624b\u65f6\u7b49 su \u56de\u8bdd(\u6388\u6743\u8fc7\u7684\u9a6c\u4e0a\u56de;\u8981\u5f39\u6388\u6743\u6846\u65f6\u7ed9\u7528\u6237\u4e00\u70b9\u65f6\u95f4)\u3002 */
        private const val ROOT_ASK_MS = 45_000L
    }
}
