package io.github.shaonialife.carptocar.zeeho

import java.net.Socket

/** Transport-independent route for the existing PXC session. */
interface ZeehoOutputLink : AutoCloseable {
    val localIp: String
    val targetIp: String
    val isLost: Boolean
    /** Called between attempts, never on the frame path. */
    fun canReuse(): Boolean = !isLost
    fun bindSocket(socket: Socket)
}
