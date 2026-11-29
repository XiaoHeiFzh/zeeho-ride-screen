package io.github.shaonialife.carptocar.zeeho

import android.content.Context

class ZeehoDashboardProfileStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("zeeho_dashboard_profile", Context.MODE_PRIVATE)
    private val legacy = context.applicationContext.getSharedPreferences("zeeho", Context.MODE_PRIVATE)

    fun load(): ZeehoDashboardProfile {
        val security = runCatching {
            ZeehoDashboardProfile.Security.valueOf(prefs.getString("security", "OPEN") ?: "OPEN")
        }.getOrDefault(ZeehoDashboardProfile.Security.OPEN)
        val oldIp = legacy.getString("dashboard_ip", null)
        val savedTransport = prefs.getString("transport", null)
        val hasConfiguredWifi = prefs.contains("ssid") || prefs.contains("name") ||
            prefs.contains("security") || oldIp != null || prefs.getLong("last_handshake_at", 0) > 0
        val transport = ZeehoInitialTransport.choose(savedTransport, hasConfiguredWifi)
        if (savedTransport == null && transport == ZeehoDashboardProfile.Transport.P2P)
            prefs.edit().putString("transport", transport.name).apply()
        val migratedIp = oldIp?.takeIf(ZeehoDashboardProfile::validIpv4) ?: "192.168.0.1"
        if (!prefs.contains("ip")) prefs.edit().putString("ip", migratedIp).apply()
        val savedName = prefs.getString("name", "AE5i Pro")
        val kind = runCatching {
            ZeehoDashboardProfile.Kind.valueOf(prefs.getString("kind", null) ?: "")
        }.getOrElse { ZeehoDashboardProfile.legacyKind(savedName) }
        val value = ZeehoDashboardProfile(
            savedName, prefs.getString("ssid", null),
            prefs.getString("bssid", null), prefs.getString("ip", migratedIp), security,
            prefs.getInt("width", 1024), prefs.getInt("height", 480), prefs.getBoolean("auto_size", true),
            kind, transport, prefs.getString("p2p_address", null),
        )
        return value.takeIf { it.valid() }
            ?: ZeehoDashboardProfile("AE5i Pro", null, null, "192.168.0.1", ZeehoDashboardProfile.Security.OPEN)
    }

    fun save(value: ZeehoDashboardProfile) {
        require(value.valid()) { "仪表档案内容无效" }
        val edit = prefs.edit().putString("name", value.name).putString("ssid", value.ssid)
            .putString("bssid", value.bssid).putString("ip", value.targetIp)
            .putString("security", value.security.name)
            .putString("transport", value.transport.name)
            .putString("p2p_address", value.p2pDeviceAddress)
            .putString("kind", value.kind.name)
            .putInt("width", value.width).putInt("height", value.height)
            .putBoolean("auto_size", value.autoSize)
        if (value.kind != ZeehoDashboardProfile.Kind.CUSTOM) {
            val key = "preset_${value.kind.name}_"
            edit.putString(key + "name", value.name).putString(key + "ssid", value.ssid)
                .putString(key + "bssid", value.bssid).putString(key + "ip", value.targetIp)
                .putString(key + "security", value.security.name)
                .putString(key + "transport", value.transport.name)
                .putString(key + "p2p_address", value.p2pDeviceAddress)
                .putInt(key + "width", value.width).putInt(key + "height", value.height)
                .putBoolean(key + "auto_size", value.autoSize)
        }
        edit.apply()
    }

    fun loadPreset(kind: ZeehoDashboardProfile.Kind): ZeehoDashboardProfile? {
        if (kind == ZeehoDashboardProfile.Kind.CUSTOM) return null
        val key = "preset_${kind.name}_"
        if (!prefs.contains(key + "name")) return null
        val security = runCatching {
            ZeehoDashboardProfile.Security.valueOf(prefs.getString(key + "security", "OPEN") ?: "OPEN")
        }.getOrDefault(ZeehoDashboardProfile.Security.OPEN)
        return ZeehoDashboardProfile(
            prefs.getString(key + "name", null), prefs.getString(key + "ssid", null),
            prefs.getString(key + "bssid", null), prefs.getString(key + "ip", "192.168.0.1"), security,
            prefs.getInt(key + "width", 1024), prefs.getInt(key + "height", 480),
            prefs.getBoolean(key + "auto_size", true), kind,
            parseTransport(prefs.getString(key + "transport", null)), prefs.getString(key + "p2p_address", null),
        ).takeIf { it.valid() }
    }

    /** One saved custom slot; preset selection never overwrites it. */
    fun loadCustom(): ZeehoDashboardProfile? {
        if (!prefs.contains("custom_name")) return null
        val security = runCatching {
            ZeehoDashboardProfile.Security.valueOf(prefs.getString("custom_security", "OPEN") ?: "OPEN")
        }.getOrDefault(ZeehoDashboardProfile.Security.OPEN)
        return ZeehoDashboardProfile(
            prefs.getString("custom_name", "自定义仪表"), prefs.getString("custom_ssid", null),
            prefs.getString("custom_bssid", null), prefs.getString("custom_ip", "192.168.0.1"), security,
            prefs.getInt("custom_width", 1024), prefs.getInt("custom_height", 480),
            prefs.getBoolean("custom_auto_size", true),
            ZeehoDashboardProfile.Kind.CUSTOM,
            parseTransport(prefs.getString("custom_transport", null)), prefs.getString("custom_p2p_address", null),
        ).takeIf { it.valid() }
    }

    fun saveCustom(value: ZeehoDashboardProfile) {
        require(value.valid()) { "自定义仪表档案内容无效" }
        require(value.kind == ZeehoDashboardProfile.Kind.CUSTOM) { "不是自定义仪表档案" }
        prefs.edit().putString("custom_name", value.name).putString("custom_ssid", value.ssid)
            .putString("custom_bssid", value.bssid).putString("custom_ip", value.targetIp)
            .putString("custom_security", value.security.name)
            .putString("custom_transport", value.transport.name)
            .putString("custom_p2p_address", value.p2pDeviceAddress)
            .putInt("custom_width", value.width).putInt("custom_height", value.height)
            .putBoolean("custom_auto_size", value.autoSize).apply()
        save(value)
    }

    fun lastHandshakeAt(): Long = prefs.getLong("last_handshake_at", 0)
    fun recordHandshake() { prefs.edit().putLong("last_handshake_at", System.currentTimeMillis()).apply() }
    fun lastConfirmedPictureAt(): Long = prefs.getLong("last_picture_at", 0)
    fun recordConfirmedPicture() { prefs.edit().putLong("last_picture_at", System.currentTimeMillis()).apply() }

    private fun parseTransport(raw: String?): ZeehoDashboardProfile.Transport = runCatching {
        ZeehoDashboardProfile.Transport.valueOf(raw ?: "WIFI")
    }.getOrDefault(ZeehoDashboardProfile.Transport.WIFI)
}
