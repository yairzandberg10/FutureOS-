package com.future.setup.receive

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.HandlerThread
import com.future.setup.SetupState
import com.future.sharednav.root.RootShell
import java.io.Closeable
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Only between the two phones: nothing here goes through the internet. */
class LocalNetwork(private val context: Context) {
    class Hotspot(val ssid: String, val password: String, private val onClose: () -> Unit) : Closeable {
        override fun close() = onClose()
    }

    /** The Wi-Fi this phone is already on, without mobile data or VPN. */
    fun onWifi(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)?.let {
            it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        } == true
    }

    fun addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isPointToPoint && !it.name.startsWith("rmnet") && !it.name.startsWith("ccmni") && !it.name.startsWith("tun") }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }
            .mapNotNull { it.hostAddress }.distinct().take(4)
    }.getOrDefault(emptyList())

    /**
     * A network with a random name and password that has no internet and closes with the move. Android only
     * opens it while location is on, so location is turned on for that time and then put back.
     */
    @SuppressLint("MissingPermission")
    fun openHotspot(): Hotspot? {
        val location = context.getSystemService(LocationManager::class.java)
        val turnedOn = !location.isLocationEnabled
        if (turnedOn) SetupState.put(context, "secure", "location_mode", "3")
        fun restore() { if (turnedOn) SetupState.put(context, "secure", "location_mode", "0") }

        val wifi = context.getSystemService(WifiManager::class.java)
        if (!wifi.isWifiEnabled) RootShell.run("svc wifi enable")
        val thread = HandlerThread("hotspot").apply { start() }
        val answer = LinkedBlockingQueue<Any>()
        try {
            wifi.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation) { answer.offer(reservation) }
                override fun onFailed(reason: Int) { answer.offer(reason) }
            }, Handler(thread.looper))
        } catch (e: Exception) {
            answer.offer(0)
        }
        val reservation = answer.poll(20, TimeUnit.SECONDS) as? WifiManager.LocalOnlyHotspotReservation
        val config = reservation?.softApConfiguration
        @Suppress("DEPRECATION") val ssid = config?.ssid
        if (reservation == null || ssid == null) {
            reservation?.close()
            thread.quitSafely()
            restore()
            return null
        }
        return Hotspot(ssid, config.passphrase.orEmpty()) {
            reservation.close()
            thread.quitSafely()
            restore()
        }
    }

    /** Lets the app find this phone when the code was typed and not scanned. */
    fun announce(port: Int): Closeable {
        val nsd = context.getSystemService(NsdManager::class.java)
        val listener = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) {}
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
        }
        nsd.registerService(NsdServiceInfo().apply { serviceName = "Future Phone"; serviceType = "_futuretransfer._tcp"; setPort(port) }, NsdManager.PROTOCOL_DNS_SD, listener)
        return Closeable { runCatching { nsd.unregisterService(listener) } }
    }
}
