package io.github.shaonialife.carptocar.zeeho

/** Prefer in-app Wi-Fi Direct pairing on a new install without rewriting existing Wi-Fi setups. */
internal object ZeehoInitialTransport {
    fun choose(saved: String?, hasConfiguredWifi: Boolean): ZeehoDashboardProfile.Transport =
        when (saved) {
            ZeehoDashboardProfile.Transport.P2P.name -> ZeehoDashboardProfile.Transport.P2P
            ZeehoDashboardProfile.Transport.WIFI.name -> ZeehoDashboardProfile.Transport.WIFI
            else -> if (hasConfiguredWifi) ZeehoDashboardProfile.Transport.WIFI
                else ZeehoDashboardProfile.Transport.P2P
        }
}
