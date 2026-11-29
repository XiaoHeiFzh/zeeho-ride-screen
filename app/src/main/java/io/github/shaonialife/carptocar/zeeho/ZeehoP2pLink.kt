@file:android.annotation.SuppressLint("MissingPermission")

package io.github.shaonialife.carptocar.zeeho

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/** Android Wi-Fi Direct route; PXC remains owned by ZeehoSession. */
class ZeehoP2pLink private constructor(
    override val localIp: String,
    override val targetIp: String,
    private val context: Context,
    private val manager: WifiP2pManager,
    private val channel: WifiP2pManager.Channel,
    private val profile: ZeehoDashboardProfile,
    private val createdHere: Boolean,
    private val onLost: () -> Unit,
) : ZeehoOutputLink {
    private val closed = AtomicBoolean(false)
    private val lost = AtomicBoolean(false)
    private val signalGeneration = AtomicInteger()
    private val signalHealth = ZeehoP2pSignalHealth()
    private val signalHandler = Handler(Looper.getMainLooper())
    override val isLost get() = lost.get()

    override fun canReuse(): Boolean {
        if (closed.get() || lost.get()) return false
        if (!hasPermission(context)) { lost.set(true); return false }
        val groupQuery = runCatching { queryGroup(manager, channel) }.getOrNull()
        val infoQuery = runCatching { queryConnection(manager, channel) }.getOrNull()
        // Android can delay either callback while the group remains healthy. The PXC socket
        // will decide whether to retry; one missing query response must not destroy the group.
        if (groupQuery?.responded != true || infoQuery?.responded != true) return true
        val current = groupQuery.value
        val info = infoQuery.value
        val valid = ZeehoLinkFreshness.matches(localIpv4(current?.`interface`),
            current?.let { ZeehoP2pPeerPolicy.targetIp(it.isGroupOwner, info?.groupOwnerAddress?.hostAddress) },
            localIp, targetIp, matches(current, profile) && info?.groupFormed == true)
        if (!valid) {
            ZeehoStages.log("仪表端", "复用直连检查失败：${groupState(current, profile)}，" +
                "群组已形成=${info?.groupFormed == true}，本机地址未变=${localIpv4(current?.`interface`) == localIp}，" +
                "仪表地址未变=${current?.let { ZeehoP2pPeerPolicy.targetIp(it.isGroupOwner, info?.groupOwnerAddress?.hostAddress) } == targetIp}")
            lost.set(true)
        }
        return valid
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (closed.get() || intent?.action != WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION) return
            ZeehoStages.log("仪表端", "已连接期间收到 P2P 连接变化广播，开始复核群组")
            signalHealth.reset()
            verifySignal(signalGeneration.incrementAndGet(), 0)
        }
    }

    private fun verifySignal(generation: Int, attempt: Int) {
        if (closed.get() || generation != signalGeneration.get()) return
        if (!hasPermission(context)) {
            ZeehoStages.log("仪表端", "直连复核：附近设备权限已失效")
            markLost(); return
        }
        val answered = AtomicBoolean(false)
        val accept: (Boolean?, String) -> Unit = { matched, groupDetail ->
            if (answered.compareAndSet(false, true) && !closed.get() && generation == signalGeneration.get()) {
                val decision = signalHealth.observe(matched)
                ZeehoStages.log("仪表端", "直连复核：第${attempt + 1}次，$groupDetail，判定=$decision")
                when (decision) {
                    ZeehoP2pSignalHealth.Decision.HEALTHY -> Unit
                    ZeehoP2pSignalHealth.Decision.LOST -> markLost()
                    ZeehoP2pSignalHealth.Decision.RECHECK -> if (attempt < 3)
                        signalHandler.postDelayed({ verifySignal(generation, attempt + 1) }, 450)
                }
            }
        }
        signalHandler.postDelayed({ accept(null, "群组查询未应答") }, 1_500)
        runCatching { manager.requestGroupInfo(channel) { group ->
            accept(matches(group, profile), groupState(group, profile))
        } }.onFailure { accept(null, "群组查询失败=${it.javaClass.simpleName}") }
    }

    private fun markLost() {
        if (!closed.get() && lost.compareAndSet(false, true)) onLost()
    }

    init {
        ContextCompat.registerReceiver(context, receiver,
            IntentFilter(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION), ContextCompat.RECEIVER_EXPORTED)
    }

    override fun bindSocket(socket: Socket) {
        // ZeehoSession binds the socket to localIp before connect. Android does not expose every
        // Wi-Fi Direct group as a ConnectivityManager Network, so Network.bindSocket is inapplicable.
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        signalGeneration.incrementAndGet()
        runCatching { context.unregisterReceiver(receiver) }
        if (createdHere) runCatching { cleanupGroup(cancelPending = false, settleMs = 5_000) }
            .onFailure { ZeehoStages.log("仪表端", "直连群组释放未完成：${it.javaClass.simpleName}") }
    }

    private fun cleanupGroup(cancelPending: Boolean, settleMs: Long) =
        cleanupGroup(manager, channel, context, profile, cancelPending, settleMs)

    companion object {
        private val ownedPeerAddress = AtomicReference<String?>()

        private fun hasPermission(context: Context): Boolean {
            val required = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES
                else Manifest.permission.ACCESS_FINE_LOCATION
            return ContextCompat.checkSelfPermission(context, required) == PackageManager.PERMISSION_GRANTED
        }

        private fun system(context: Context): Pair<WifiP2pManager, WifiP2pManager.Channel> {
            if (!hasPermission(context)) throw SecurityException("请允许附近设备权限后重新连接仪表")
            val manager = context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
                ?: error("这台手机未提供 WLAN 直连接口")
            val channel = manager.initialize(context.applicationContext, Looper.getMainLooper(), null)
                ?: error("无法初始化 WLAN 直连")
            return manager to channel
        }

        /** UI discovery never pairs or disconnects any device. */
        fun discover(context: Context, done: (List<WifiP2pDevice>, String?) -> Unit): AutoCloseable {
            val (manager, channel) = try { system(context) }
                catch (error: Exception) { done(emptyList(), error.message); return AutoCloseable {} }
            val handler = Handler(Looper.getMainLooper())
            val closed = AtomicBoolean(false)
            val finish: (List<WifiP2pDevice>, String?) -> Unit = { devices, failure ->
                if (closed.compareAndSet(false, true)) {
                    runCatching { manager.stopPeerDiscovery(channel, null) }
                    done(devices, failure)
                }
            }
            val cancel = AutoCloseable {
                if (closed.compareAndSet(false, true))
                    runCatching { manager.stopPeerDiscovery(channel, null) }
            }
            handler.postDelayed({ finish(emptyList(), "搜索超时，请确认仪表投屏页面已打开后重试") }, 9_000)
            try {
                manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() = queryLater()
                    override fun onFailure(reason: Int) {
                        runCatching {
                            manager.requestGroupInfo(channel) { group ->
                                val connected = if (group?.isGroupOwner == true)
                                    group.clientList.toList() else listOfNotNull(group?.owner)
                                finish(connected, if (connected.isNotEmpty()) null else if (reason == WifiP2pManager.BUSY)
                                    "手机正在处理另一个 WLAN 直连请求，请稍后重试"
                                    else "系统无法搜索 WLAN 直连设备（代码 $reason）；请检查手机 WLAN 与定位开关")
                            }
                        }.onFailure { finish(emptyList(), it.message) }
                    }
                    private fun queryLater() {
                        handler.postDelayed({
                            if (closed.get()) return@postDelayed
                            runCatching {
                                manager.requestPeers(channel) { peers ->
                                    if (closed.get()) return@requestPeers
                                    val scanned = peers.deviceList.toList()
                                    runCatching {
                                        manager.requestGroupInfo(channel) { group ->
                                            val connected = if (group?.isGroupOwner == true)
                                                group.clientList.toList() else listOfNotNull(group?.owner)
                                            val byAddress = (connected + scanned).associateBy { it.deviceAddress.lowercase() }
                                            val devices = ZeehoP2pPeerPolicy.merge((connected + scanned).map {
                                                ZeehoP2pPeerPolicy.Peer(it.deviceName, it.deviceAddress)
                                            }, null).mapNotNull { byAddress[it.address.lowercase()] }
                                                .sortedWith(compareBy({ !connected.any { member -> member.deviceAddress.equals(it.deviceAddress, true) } },
                                                    { !it.deviceName.startsWith("ZEEHO", true) }, { it.deviceName }))
                                            finish(devices, null)
                                        }
                                    }.onFailure { finish(emptyList(), it.message) }
                                }
                            }.onFailure { finish(emptyList(), it.message) }
                        }, 1_800)
                    }
                })
            } catch (error: Exception) { finish(emptyList(), error.message) }
            return cancel
        }

        /** Runs on output worker. A peer name alone must resolve uniquely before connect. */
        fun acquire(context: Context, profile: ZeehoDashboardProfile, onLost: () -> Unit,
                    onProgress: (String) -> Unit = {}): ZeehoP2pLink {
            require(profile.transport == ZeehoDashboardProfile.Transport.P2P)
            require(profile.p2pDeviceAddress != null || profile.ssid != null) {
                "请先在设置中选择要连接的 WLAN 直连仪表"
            }
            val app = context.applicationContext
            logPreflight(app, profile)
            val (manager, channel) = system(app)
            val events = runCatching { P2pEventTrace(app) }.getOrElse {
                ZeehoStages.log("仪表端", "P2P 广播监听未启用：${it.javaClass.simpleName}")
                null
            }
            try {
            onProgress("正在检查手机现有的 WLAN 直连群组")
            val existing = observedGroup(manager, channel)
            ZeehoStages.log("仪表端", "初始群组：${groupState(existing, profile)}")
            if (matches(existing, profile)) {
                onProgress("已找到记住的仪表，正在复用直连")
                val deadline = System.currentTimeMillis() + 10_000
                while (System.currentTimeMillis() < deadline) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException()
                    val current = observedGroup(manager, channel) ?: break
                    if (!matches(current, profile)) break
                    val info = connection(manager, channel)
                    if (current.isGroupOwner)
                        error("手机成为直连群组所有者，无法确定仪表 IP；请在仪表上重新打开投屏")
                    if (ZeehoP2pPeerPolicy.readyForPxc(true, info?.groupFormed == true,
                            localIpv4(current.`interface`), current.isGroupOwner,
                            info?.groupOwnerAddress?.hostAddress))
                        return fromGroup(app, manager, channel, profile, current, info,
                            ownedPeerAddress.get()?.equals(profile.p2pDeviceAddress, true) == true, onLost)
                    Thread.sleep(500)
                }
                if (matches(observedGroup(manager, channel), profile))
                    throw java.net.SocketTimeoutException("直连群组地址未就绪")
            }
            if (observedGroup(manager, channel) != null)
                error("手机当前正与另一台 WLAN 直连设备连接；请先在系统中断开该群组")
            onProgress("正在搜索已记住的仪表 WLAN 直连设备")
            val peers = findPeers(manager, channel, profile, onProgress)
            // The user may join from system settings while discovery is running. Do not
            // submit a second connect request against the group that is already forming.
            val joinedDuringDiscovery = queryGroup(manager, channel).value
            if (matches(joinedDuringDiscovery, profile)) {
                onProgress("已发现仪表直连，正在等待系统分配地址")
                val deadline = SystemClock.elapsedRealtime() + 10_000
                while (SystemClock.elapsedRealtime() < deadline) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException()
                    val current = queryGroup(manager, channel).value ?: break
                    if (!matches(current, profile)) break
                    val info = connection(manager, channel)
                    if (current.isGroupOwner)
                        error("手机成为直连群组所有者，无法确定仪表 IP；请在仪表上重新打开投屏")
                    if (ZeehoP2pPeerPolicy.readyForPxc(true, info?.groupFormed == true,
                            localIpv4(current.`interface`), current.isGroupOwner,
                            info?.groupOwnerAddress?.hostAddress))
                        return fromGroup(app, manager, channel, profile, current, info, false, onLost)
                    Thread.sleep(500)
                }
                if (matches(queryGroup(manager, channel).value, profile))
                    throw java.net.SocketTimeoutException("直连群组地址未就绪")
            }
            val selected = ZeehoP2pPeerPolicy.choose(peers.map { ZeehoP2pPeerPolicy.Peer(it.deviceName, it.deviceAddress) },
                profile.ssid, profile.p2pDeviceAddress)
            // Honor returned ERROR(0) immediately when connect() used a saved address
            // absent from this scan. A saved identity is not proof that the peer is
            // presently advertising; wait for discovery or a system-owned group.
            val address = selected?.address
            if (address == null) {
                runCatching { manager.stopPeerDiscovery(channel, null) }
                onProgress("一分钟内未发现 ${profile.ssid ?: "自己的仪表"}；请在系统 WLAN 直连中连接，连上后 App 会自动继续")
                val deadline = SystemClock.elapsedRealtime() + ZeehoP2pPairingPolicy.SYSTEM_ASSIST_MILLIS
                while (SystemClock.elapsedRealtime() < deadline) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException()
                    val group = queryGroup(manager, channel).value
                    val info = connection(manager, channel)
                    if (ZeehoP2pPeerPolicy.readyForPxc(matches(group, profile),
                            info?.groupFormed == true, localIpv4(group?.`interface`),
                            group?.isGroupOwner == true, info?.groupOwnerAddress?.hostAddress))
                        return fromGroup(app, manager, channel, profile, checkNotNull(group), info, false, onLost)
                    Thread.sleep(500)
                }
                error("未发现已记住的仪表直连设备；请确认仪表已开机并开启投屏")
            }
            ZeehoStages.log("仪表端", "直连目标 ${selected.name} · 扫描地址与已保存配置匹配")
            val config = WifiP2pConfig().apply {
                deviceAddress = address
                wps.setup = WpsInfo.PBC
                groupOwnerIntent = 0 // Prefer the instrument as group owner; verify the result below.
            }
            ZeehoStages.log("仪表端", "配对参数：来源=本次扫描，扫描列表含目标=true，WPS=PBC，手机群主意向=0")
            var connected = false
            var requestSubmitted = false
            var systemAssist = false
            fun awaitTargetGroup(timeoutMs: Long, appOwned: Boolean): ZeehoP2pLink? {
                val deadline = SystemClock.elapsedRealtime() + timeoutMs
                var previous = ""
                var queries = 0
                var groupTimeouts = 0
                var infoTimeouts = 0
                var stateChanges = 0
                while (SystemClock.elapsedRealtime() < deadline) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedException()
                    val groupQuery = queryGroup(manager, channel)
                    val infoQuery = queryConnection(manager, channel)
                    val current = groupQuery.value
                    val info = infoQuery.value
                    queries++
                    if (!groupQuery.responded) groupTimeouts++
                    if (!infoQuery.responded) infoTimeouts++
                    val state = "${groupState(current, profile)}，连接信息应答=${infoQuery.responded}，" +
                        "群组已形成=${info?.groupFormed == true}，群主地址存在=${info?.groupOwnerAddress != null}，" +
                        "本机IPv4存在=${localIpv4(current?.`interface`) != null}"
                    if (state != previous) {
                        if (stateChanges++ < 40) ZeehoStages.log("仪表端", "等待直连状态：$state")
                        previous = state
                    }
                    if (matches(current, profile) && current?.isGroupOwner == true)
                        error("手机成为直连群组所有者，无法确定仪表 IP；请在仪表上重新打开投屏")
                    if (ZeehoP2pPeerPolicy.readyForPxc(matches(current, profile),
                            info?.groupFormed == true, localIpv4(current?.`interface`),
                            current?.isGroupOwner == true, info?.groupOwnerAddress?.hostAddress)) {
                        checkNotNull(current)
                        return fromGroup(app, manager, channel, profile, current, info, appOwned, onLost)
                    }
                    Thread.sleep(500)
                }
                ZeehoStages.log("仪表端", "等待直连结束：预算=${timeoutMs}ms，查询=$queries，" +
                    "群组查询超时=$groupTimeouts，连接信息查询超时=$infoTimeouts，末状态=$previous")
                return null
            }
            try {
                onProgress("正在请求系统配对；出现确认提示时请允许")
                val accepted = CountDownLatch(1)
                val rejection = AtomicReference<Int?>()
                val requestAt = SystemClock.elapsedRealtime()
                requestSubmitted = true
                manager.connect(channel, config, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        ZeehoStages.log("仪表端", "App 配对请求已受理，耗时=${SystemClock.elapsedRealtime() - requestAt}ms")
                        accepted.countDown()
                    }
                    override fun onFailure(reason: Int) {
                        ZeehoStages.log("仪表端", "App 配对请求被拒绝：${reasonName(reason)}，" +
                            "耗时=${SystemClock.elapsedRealtime() - requestAt}ms")
                        rejection.set(reason); accepted.countDown()
                    }
                })
                if (!accepted.await(6, TimeUnit.SECONDS)) {
                    ZeehoStages.log("仪表端", "App 配对请求 6 秒内无回调")
                    error("WLAN 直连配对请求未响应")
                }
                val reason = rejection.get()
                if (reason != null && !ZeehoP2pPairingPolicy.shouldOfferSystemAssist(reason))
                    error("WLAN 直连配对请求失败（系统代码 $reason）")
                if (reason == null) onProgress("配对请求已受理，正在等待群组和仪表地址")
                else ZeehoStages.log("仪表端", "系统未受理 App 直连请求：ERROR=$reason；先检查群组是否仍形成")
                val automatic = awaitTargetGroup(if (reason == null) 25_000 else 3_000,
                    appOwned = reason == null)
                if (automatic != null) {
                    if (reason == null) ownedPeerAddress.set(address)
                    onProgress("仪表直连已建立，正在进入视频会话")
                    connected = true
                    return automatic
                }
                systemAssist = true
                // An ERROR callback means this channel has no accepted request. Cancelling now
                // could also cancel a user-initiated negotiation in the system settings page.
                if (reason == null) cancelPendingConnect(manager, channel)
                runCatching { manager.stopPeerDiscovery(channel, null) }
                onProgress("手机未能自动配对；请在系统 WLAN 直连中连接 ${profile.ssid ?: "已记住的仪表"}，连接后 App 会自动继续")
                val manual = awaitTargetGroup(ZeehoP2pPairingPolicy.SYSTEM_ASSIST_MILLIS,
                    appOwned = false)
                if (manual != null) {
                    onProgress("已发现系统建立的仪表直连，正在进入视频会话")
                    connected = true
                    return manual
                }
                error("手机未能自动建立仪表直连；请在系统 WLAN 直连中连接已记住的仪表后重试")
            } finally {
                if (!connected) runCatching { manager.stopPeerDiscovery(channel, null) }
                if (!connected && requestSubmitted && !systemAssist)
                    runCatching { cleanupGroup(manager, channel, app, profile, true, 5_000) }
                        .onFailure { ZeehoStages.log("仪表端", "取消直连后清理未完成：${it.javaClass.simpleName}") }
            }
            } finally { events?.close() }
        }

        private fun logPreflight(context: Context, profile: ZeehoDashboardProfile) {
            val wifi = runCatching { (context.getSystemService(Context.WIFI_SERVICE) as WifiManager).isWifiEnabled }
                .getOrNull()
            val location = runCatching {
                (context.getSystemService(Context.LOCATION_SERVICE) as LocationManager).isLocationEnabled
            }.getOrNull()
            val supported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)
            ZeehoStages.log("仪表端", "直连环境：Android=${Build.VERSION.SDK_INT}，厂商=${Build.MANUFACTURER}，" +
                "机型=${Build.MODEL}，Wi-Fi=$wifi，定位服务=$location，P2P硬件=$supported，" +
                "附近设备权限=${hasPermission(context)}，已存目标地址=${profile.p2pDeviceAddress != null}，" +
                "已存设备名=${profile.ssid != null}")
        }

        private fun reasonName(reason: Int): String = when (reason) {
            WifiP2pManager.ERROR -> "ERROR(0，系统内部错误)"
            WifiP2pManager.BUSY -> "BUSY(2，系统忙)"
            WifiP2pManager.P2P_UNSUPPORTED -> "P2P_UNSUPPORTED(1，不支持)"
            else -> "系统代码 $reason"
        }

        private fun awaitP2pReady(manager: WifiP2pManager, channel: WifiP2pManager.Channel,
                                  onProgress: (String) -> Unit) {
            val began = SystemClock.elapsedRealtime()
            val deadline = began + 15_000
            var previous = -1
            onProgress("正在等待手机 WLAN 直连就绪")
            while (SystemClock.elapsedRealtime() < deadline) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                val latch = CountDownLatch(1)
                val state = AtomicInteger(-1)
                runCatching {
                    manager.requestP2pState(channel) { value -> state.set(value); latch.countDown() }
                }.onFailure { latch.countDown() }
                latch.await(1, TimeUnit.SECONDS)
                val value = state.get()
                if (value != previous) {
                    ZeehoStages.log("仪表端", "扫描前直连状态=${if (value == WifiP2pManager.WIFI_P2P_STATE_ENABLED) "ENABLED" else if (value == WifiP2pManager.WIFI_P2P_STATE_DISABLED) "DISABLED" else "UNKNOWN"}，等待=${SystemClock.elapsedRealtime() - began}ms")
                    previous = value
                }
                if (value == WifiP2pManager.WIFI_P2P_STATE_ENABLED) return
                if (value == -1 && SystemClock.elapsedRealtime() - began >= 3_000) {
                    ZeehoStages.log("仪表端", "直连状态查询未应答，改用主动发现验证")
                    return
                }
                Thread.sleep(500)
            }
            ZeehoStages.log("仪表端", "等待直连就绪 15 秒仍未启用；尝试主动扫描并保留系统连接入口")
        }

        private fun groupState(group: WifiP2pGroup?, profile: ZeehoDashboardProfile): String =
            if (group == null) "无群组" else "有群组，目标匹配=${matches(group, profile)}，" +
                "手机为群主=${group.isGroupOwner}，成员数=${group.clientList.size}，接口存在=${group.`interface` != null}"

        /** Broadcast trace is bounded and scoped to one connection attempt. */
        private class P2pEventTrace(private val context: Context) : AutoCloseable {
            private val counts = ConcurrentHashMap<String, AtomicInteger>()
            private val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    val action = intent?.action ?: return
                    val count = counts.computeIfAbsent(action) { AtomicInteger() }.incrementAndGet()
                    if (count > 12) return
                    val detail = when (action) {
                        WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION ->
                            "，Wi-Fi Direct 状态=${intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)}"
                        WifiP2pManager.WIFI_P2P_DISCOVERY_CHANGED_ACTION ->
                            "，发现状态=${intent.getIntExtra(WifiP2pManager.EXTRA_DISCOVERY_STATE, -1)}"
                        else -> ""
                    }
                    ZeehoStages.log("仪表端", "P2P 广播：${action.substringAfterLast('.')} 第${count}次$detail")
                }
            }
            init {
                val filter = IntentFilter().apply {
                    addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
                    addAction(WifiP2pManager.WIFI_P2P_DISCOVERY_CHANGED_ACTION)
                    addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
                    addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
                }
                ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            }
            override fun close() {
                runCatching { context.unregisterReceiver(receiver) }
                counts.forEach { (action, count) ->
                    if (count.get() > 12) ZeehoStages.log("仪表端", "P2P 广播汇总：${action.substringAfterLast('.')} 共${count.get()}次")
                }
            }
        }

        private fun cancelPendingConnect(manager: WifiP2pManager, channel: WifiP2pManager.Channel) {
            val finished = CountDownLatch(1)
            runCatching {
                manager.cancelConnect(channel, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() { finished.countDown() }
                    override fun onFailure(reason: Int) { finished.countDown() }
                })
            }.onFailure { finished.countDown() }
            finished.await(2, TimeUnit.SECONDS)
        }

        /** Bounded cancellation. Only a group containing the selected peer may be removed. */
        private fun cleanupGroup(manager: WifiP2pManager, channel: WifiP2pManager.Channel,
                                 context: Context, profile: ZeehoDashboardProfile,
                                 cancelPending: Boolean, settleMs: Long) {
            if (!hasPermission(context)) return
            val interrupted = Thread.interrupted()
            try {
                if (cancelPending) {
                    val cancelled = CountDownLatch(1)
                    runCatching {
                        manager.cancelConnect(channel, object : WifiP2pManager.ActionListener {
                            override fun onSuccess() { cancelled.countDown() }
                            override fun onFailure(reason: Int) { cancelled.countDown() }
                        })
                    }.onFailure { cancelled.countDown() }
                    cancelled.await(2, TimeUnit.SECONDS)
                }
                val deadline = System.currentTimeMillis() + settleMs
                var confirmedAbsent = false
                do {
                    val result = queryGroup(manager, channel)
                    if (result.responded) {
                        if (matches(result.value, profile)) {
                            confirmedAbsent = false
                            val removed = CountDownLatch(1)
                            runCatching {
                                manager.removeGroup(channel, object : WifiP2pManager.ActionListener {
                                    override fun onSuccess() { removed.countDown() }
                                    override fun onFailure(reason: Int) { removed.countDown() }
                                })
                            }.onFailure { removed.countDown() }
                            removed.await(2, TimeUnit.SECONDS)
                        } else if (result.value == null) confirmedAbsent = true
                        else return // A different owner's group must be left alone.
                    }
                    if (!cancelPending && confirmedAbsent) break
                    Thread.sleep(250)
                } while (System.currentTimeMillis() < deadline)
                if (confirmedAbsent && ownedPeerAddress.get()?.equals(profile.p2pDeviceAddress, true) == true)
                    ownedPeerAddress.set(null)
                if (!confirmedAbsent) ZeehoStages.log("仪表端", "直连群组释放状态未确认；下次连接会重新检查")
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally {
                if (interrupted) Thread.currentThread().interrupt()
            }
        }

        private fun fromGroup(context: Context, manager: WifiP2pManager, channel: WifiP2pManager.Channel,
                              profile: ZeehoDashboardProfile, group: WifiP2pGroup, info: WifiP2pInfo?,
                              createdHere: Boolean, onLost: () -> Unit): ZeehoP2pLink {
            val local = localIpv4(group.`interface`) ?: error("直连群组没有取得本机 IPv4 地址")
            val target = ZeehoP2pPeerPolicy.targetIp(group.isGroupOwner,
                info?.groupOwnerAddress?.hostAddress)
                ?: error(if (group.isGroupOwner) "手机成为直连群组所有者，无法确定仪表 IP；请断开后在仪表上重新打开投屏"
                    else "直连群组没有提供仪表 IP")
            ZeehoStages.log("仪表端", "直连已就绪：${groupState(group, profile)}，" +
                "本机地址存在=true，仪表地址存在=true，来源=${if (createdHere) "App 配对" else "已有或系统群组"}")
            return ZeehoP2pLink(local, target, context, manager, channel, profile, createdHere, onLost)
        }

        private fun findPeers(manager: WifiP2pManager, channel: WifiP2pManager.Channel,
                              profile: ZeehoDashboardProfile,
                              onProgress: (String) -> Unit): List<WifiP2pDevice> {
            awaitP2pReady(manager, channel, onProgress)
            val started = CountDownLatch(1)
            val discoveryResult = AtomicReference("未响应")
            val initialAccepted = AtomicBoolean(false)
            val scanRequestedAt = SystemClock.elapsedRealtime()
            runCatching { manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() { initialAccepted.set(true); discoveryResult.set("已受理"); started.countDown() }
                override fun onFailure(reason: Int) {
                    discoveryResult.set("失败，${reasonName(reason)}"); started.countDown()
                }
            }) }.onFailure { discoveryResult.set("异常 ${it.javaClass.simpleName}"); started.countDown() }
            started.await(3, TimeUnit.SECONDS)
            ZeehoStages.log("仪表端", "主动扫描请求：${discoveryResult.get()}，" +
                "回调等待=${SystemClock.elapsedRealtime() - scanRequestedAt}ms")
            val scanBudget = ZeehoP2pPairingPolicy.discoveryMillis(profile.p2pDeviceAddress != null)
            val deadline = SystemClock.elapsedRealtime() + scanBudget
            var last = emptyList<WifiP2pDevice>()
            var nextProgress = SystemClock.elapsedRealtime() + 10_000
            var nextGroupCheck = SystemClock.elapsedRealtime()
            var joinedGroup = false
            var samples = 0
            var peerTimeouts = 0
            var maxPeers = 0
            var sameNameDifferentAddress = 0
            var previousPeerState = ""
            var peerChanges = 0
            var lastPeerChangeAt = scanRequestedAt
            var lastRestartAt = scanRequestedAt
            var restartCount = 0
            var restartAttempts = 0
            var discoveryAccepted = initialAccepted.get()
            var nextDiscoveryStateCheck = scanRequestedAt
            var discoveryState: Int? = if (discoveryAccepted) null else WifiP2pManager.WIFI_P2P_DISCOVERY_STOPPED
            var discoveryStateTimeouts = 0
            while (SystemClock.elapsedRealtime() < deadline) {
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                val latch = CountDownLatch(1)
                val observed = AtomicReference<List<WifiP2pDevice>?>()
                manager.requestPeers(channel) { peers ->
                    observed.set(peers.deviceList.toList()); latch.countDown()
                }
                if (latch.await(2, TimeUnit.SECONDS)) {
                    last = observed.get() ?: emptyList()
                    samples++
                    maxPeers = maxOf(maxPeers, last.size)
                    sameNameDifferentAddress = maxOf(sameNameDifferentAddress,
                        last.count { it.deviceName == profile.ssid &&
                            profile.p2pDeviceAddress != null &&
                            !it.deviceAddress.equals(profile.p2pDeviceAddress, true) })
                    val exact = last.count { profile.p2pDeviceAddress != null &&
                        it.deviceAddress.equals(profile.p2pDeviceAddress, true) }
                    val byName = last.count { profile.ssid != null && it.deviceName == profile.ssid }
                    val peerState = "设备数=${last.size}，地址匹配=$exact，名称匹配=$byName，" +
                        "匹配设备状态=${last.firstOrNull { profile.p2pDeviceAddress != null &&
                            it.deviceAddress.equals(profile.p2pDeviceAddress, true) }?.status ?: "无"}"
                    if (peerState != previousPeerState) {
                        if (peerChanges++ < 40) ZeehoStages.log("仪表端", "扫描设备变化：$peerState")
                        previousPeerState = peerState
                        lastPeerChangeAt = SystemClock.elapsedRealtime()
                    }
                } else peerTimeouts++
                val targetFound = ZeehoP2pPeerPolicy.choose(last.map {
                    ZeehoP2pPeerPolicy.Peer(it.deviceName, it.deviceAddress)
                }, profile.ssid, profile.p2pDeviceAddress) != null
                if (targetFound) {
                    ZeehoStages.log("仪表端", "目标首次出现：开始扫描后 ${SystemClock.elapsedRealtime() - scanRequestedAt}ms；刷新次数=$restartCount")
                    break
                }
                val now = SystemClock.elapsedRealtime()
                if (now >= nextGroupCheck) {
                    nextGroupCheck = now + 2_000
                    joinedGroup = matches(queryGroup(manager, channel).value, profile)
                    if (joinedGroup) break
                }
                if (Build.VERSION.SDK_INT >= 29 && now >= nextDiscoveryStateCheck) {
                    nextDiscoveryStateCheck = now + 2_000
                    val stateLatch = CountDownLatch(1)
                    val stateValue = AtomicInteger(-1)
                    runCatching {
                        manager.requestDiscoveryState(channel) { state ->
                            stateValue.set(state); stateLatch.countDown()
                        }
                    }.onFailure {
                        ZeehoStages.log("仪表端", "发现状态查询异常：${it.javaClass.simpleName}")
                        stateLatch.countDown()
                    }
                    if (stateLatch.await(1, TimeUnit.SECONDS) && stateValue.get() != -1) {
                        val fresh = stateValue.get()
                        if (discoveryState != fresh) ZeehoStages.log("仪表端", "发现状态变化：${discoveryStateName(discoveryState)} → ${discoveryStateName(fresh)}，扫描后 ${now - scanRequestedAt}ms")
                        discoveryState = fresh
                    } else discoveryStateTimeouts++
                }
                val decision = ZeehoP2pDiscoveryPolicy.action(now - scanRequestedAt,
                    now - lastPeerChangeAt, now - lastRestartAt, restartCount,
                    !discoveryAccepted || discoveryState == WifiP2pManager.WIFI_P2P_DISCOVERY_STOPPED, false)
                if (decision != ZeehoP2pDiscoveryPolicy.Action.NONE) {
                    restartAttempts++
                    lastRestartAt = SystemClock.elapsedRealtime()
                    ZeehoStages.log("仪表端", "重新发起发现：尝试第${restartAttempts}次，已受理刷新=$restartCount 次，原因=$decision，" +
                        "距上次列表变化=${now - lastPeerChangeAt}ms，状态=${discoveryStateName(discoveryState)}")
                    if (discoveryAccepted) {
                        val stopLatch = CountDownLatch(1)
                        val stopResult = AtomicReference("未响应")
                        runCatching { manager.stopPeerDiscovery(channel, object : WifiP2pManager.ActionListener {
                            override fun onSuccess() { stopResult.set("已受理"); stopLatch.countDown() }
                            override fun onFailure(reason: Int) { stopResult.set("失败 ${reasonName(reason)}"); stopLatch.countDown() }
                        }) }.onFailure { stopResult.set("异常 ${it.javaClass.simpleName}"); stopLatch.countDown() }
                        stopLatch.await(2, TimeUnit.SECONDS)
                        ZeehoStages.log("仪表端", "停止旧发现：${stopResult.get()}")
                    }
                    val restartLatch = CountDownLatch(1)
                    val restartResult = AtomicReference("未响应")
                    val accepted = AtomicBoolean(false)
                    runCatching { manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
                        override fun onSuccess() { accepted.set(true); restartResult.set("已受理"); restartLatch.countDown() }
                        override fun onFailure(reason: Int) { restartResult.set("失败 ${reasonName(reason)}"); restartLatch.countDown() }
                    }) }.onFailure { restartResult.set("异常 ${it.javaClass.simpleName}"); restartLatch.countDown() }
                    restartLatch.await(3, TimeUnit.SECONDS)
                    discoveryAccepted = accepted.get()
                    if (discoveryAccepted) restartCount++
                    ZeehoStages.log("仪表端", "重新发现结果：${restartResult.get()}，总扫描时间=${SystemClock.elapsedRealtime() - scanRequestedAt}ms")
                    discoveryState = if (discoveryAccepted) null else WifiP2pManager.WIFI_P2P_DISCOVERY_STOPPED
                    nextDiscoveryStateCheck = SystemClock.elapsedRealtime()
                }
                if (now >= nextProgress) {
                    val remaining = ((deadline - now).coerceAtLeast(0) + 999) / 1_000
                    onProgress("正在搜索 ${profile.ssid ?: "已记住的仪表"}，约 $remaining 秒后尝试连接")
                    nextProgress = now + 10_000
                }
                Thread.sleep(500)
            }
            // connect() ends discovery itself. Stopping here can flush the peer cache
            // before the caller submits the connection request on some Android builds.
            ZeehoStages.log("仪表端", "扫描采样 $samples 次，最多发现 $maxPeers 台设备；" +
                "同名但地址不同 $sameNameDifferentAddress 台；设备列表查询超时 $peerTimeouts 次；" +
                "发现状态查询超时 $discoveryStateTimeouts 次；重新发现请求 $restartAttempts 次，受理 $restartCount 次")
            ZeehoStages.log("仪表端", if (joinedGroup)
                "搜索时检测到目标直连群组，复用系统建立的连接" else if (ZeehoP2pPeerPolicy.choose(last.map {
                    ZeehoP2pPeerPolicy.Peer(it.deviceName, it.deviceAddress)
                }, profile.ssid, profile.p2pDeviceAddress) != null)
                "主动扫描找到已记住的仪表" else "主动扫描 ${scanBudget / 1_000} 秒未找到已记住的仪表；等待系统辅助连接")
            return last
        }

        private data class Query<T>(val responded: Boolean, val value: T?)

        private fun discoveryStateName(state: Int?): String = when (state) {
            WifiP2pManager.WIFI_P2P_DISCOVERY_STARTED -> "STARTED"
            WifiP2pManager.WIFI_P2P_DISCOVERY_STOPPED -> "STOPPED"
            else -> "UNKNOWN"
        }

        private fun queryGroup(manager: WifiP2pManager, channel: WifiP2pManager.Channel): Query<WifiP2pGroup> {
            val latch = CountDownLatch(1)
            var value: WifiP2pGroup? = null
            manager.requestGroupInfo(channel) { value = it; latch.countDown() }
            return Query(latch.await(2, TimeUnit.SECONDS), value)
        }

        private fun observedGroup(manager: WifiP2pManager, channel: WifiP2pManager.Channel): WifiP2pGroup? {
            repeat(3) {
                val query = queryGroup(manager, channel)
                if (query.responded) return query.value
                Thread.sleep(200)
            }
            throw java.net.SocketTimeoutException("手机未回应 WLAN 直连状态查询；请稍后重试")
        }

        private fun queryConnection(manager: WifiP2pManager, channel: WifiP2pManager.Channel): Query<WifiP2pInfo> {
            val latch = CountDownLatch(1)
            var value: WifiP2pInfo? = null
            manager.requestConnectionInfo(channel) { value = it; latch.countDown() }
            return Query(latch.await(2, TimeUnit.SECONDS), value)
        }

        private fun connection(manager: WifiP2pManager, channel: WifiP2pManager.Channel): WifiP2pInfo? =
            queryConnection(manager, channel).value

        private fun matches(group: WifiP2pGroup?, profile: ZeehoDashboardProfile): Boolean {
            if (group == null) return false
            val members = listOfNotNull(group.owner) + group.clientList.filterNotNull()
            return ZeehoP2pPeerPolicy.contains(members.map {
                ZeehoP2pPeerPolicy.Peer(it.deviceName, it.deviceAddress)
            }, profile.ssid, profile.p2pDeviceAddress)
        }

        private fun localIpv4(name: String?): String? = runCatching {
            NetworkInterface.getByName(name)?.inetAddresses?.toList()
                ?.filterIsInstance<Inet4Address>()?.firstOrNull { !it.isLoopbackAddress }?.hostAddress
        }.getOrNull()
    }
}
