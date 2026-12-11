package com.custom.teldrive.nativeapp.engine

import java.net.InetAddress
import java.net.ServerSocket

/** Allocates a free loopback port for one engine instance. */
object PortAllocator {

    const val PREFERRED_START = 18_080

    /** Binds an ephemeral loopback socket, records the port, and releases it. */
    fun allocateFreePort(preferred: Int = 0): Int {
        if (preferred > 0 && isPortFree(preferred)) return preferred
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { socket ->
            socket.reuseAddress = true
            return socket.localPort
        }
    }

    fun isPortFree(port: Int): Boolean = try {
        ServerSocket(port, 1, InetAddress.getByName("127.0.0.1")).use { true }
    } catch (_: Exception) {
        false
    }
}
