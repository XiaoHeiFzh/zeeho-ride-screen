package io.github.shaonialife.carptocar.zeeho

internal object ZeehoLinkFreshness {
    fun matches(currentLocal: String?, currentTarget: String?,
                savedLocal: String, savedTarget: String, samePeer: Boolean): Boolean =
        samePeer && currentLocal == savedLocal && currentTarget == savedTarget
}
