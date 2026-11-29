package io.github.shaonialife.carptocar.zeeho

internal enum class ZeehoStartDecision {
    ADD_INSTRUMENT, CONFIGURE_WIFI, CONNECT;

    companion object {
        fun forProfile(profile: ZeehoDashboardProfile, hasExplicitNetwork: Boolean = false): ZeehoStartDecision =
            when {
                profile.transport == ZeehoDashboardProfile.Transport.P2P &&
                    profile.p2pDeviceAddress == null && profile.ssid == null -> ADD_INSTRUMENT
                profile.transport == ZeehoDashboardProfile.Transport.WIFI && profile.ssid == null &&
                    !hasExplicitNetwork -> CONFIGURE_WIFI
                else -> CONNECT
            }
    }
}
