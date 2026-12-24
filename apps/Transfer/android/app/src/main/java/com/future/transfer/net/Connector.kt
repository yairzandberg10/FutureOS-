package com.future.transfer.net

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import com.future.transfer.protocol.PairingLink
import com.future.transfer.protocol.UsbPackets
import java.io.Closeable
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** An open line to the new phone, still before the code is checked. */
class Line(val input: InputStream, val output: OutputStream, private val onClose: () -> Unit) : Closeable {
    override fun close() { runCatching(onClose) }
}

/** The new phone isn't there: another network, or its screen moved on. */
class NotFoundException : IOException("the new phone was not found")

/** Three ways to the new phone: the network both are on, the hotspot it opened, or the cable. */
class Connector(context: Context) {
    private val context = context.applicationContext
    private val connectivity = this.context.getSystemService(ConnectivityManager::class.java)

    fun open(link: PairingLink): Line {
        // Both on the same Wi-Fi already? Then there's no need to switch networks.
        tryHosts(link, wifiNetwork())?.let { return it }
        val ssid = link.ssid ?: throw NotFoundException()
        val (network, release) = if (Build.VERSION.SDK_INT >= 29) joinHotspot(ssid, link.password.orEmpty()) else joinHotspotLegacy(ssid, link.password.orEmpty())
        // The address can take a moment after joining.
        repeat(5) {
            tryHosts(link, network)?.let { line -> return Line(line.input, line.output) { line.close(); release() } }
            Thread.sleep(700)
        }
        release()
        throw NotFoundException()
    }

    private fun tryHosts(link: PairingLink, network: Network?): Line? {
        for (host in link.hosts) {
            val s = Socket()
            try {
                network?.bindSocket(s)
                s.connect(InetSocketAddress(host, link.port), 2500)
                s.tcpNoDelay = true
                s.soTimeout = 120_000
                return Line(s.getInputStream().buffered(1 shl 16), s.getOutputStream()) { s.close() }
            } catch (e: IOException) {
                runCatching { s.close() }
            }
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun wifiNetwork(): Network? = connectivity.allNetworks.firstOrNull {
        connectivity.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    /** Android shows its own "connect to this device?" question, and the regular Wi-Fi comes back when we let go. */
    @androidx.annotation.RequiresApi(29)
    private fun joinHotspot(ssid: String, password: String): Pair<Network, () -> Unit> {
        val spec = WifiNetworkSpecifier.Builder().setSsid(ssid).apply { if (password.isNotEmpty()) setWpa2Passphrase(password) }.build()
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(spec).build()
        val answer = LinkedBlockingQueue<Any>()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { answer.offer(network) }
            override fun onUnavailable() { answer.offer(Unit) }
        }
        connectivity.requestNetwork(request, callback)
        val network = answer.poll(90, TimeUnit.SECONDS) as? Network
        if (network == null) {
            runCatching { connectivity.unregisterNetworkCallback(callback) }
            throw NotFoundException()
        }
        return network to { connectivity.unregisterNetworkCallback(callback) }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun joinHotspotLegacy(ssid: String, password: String): Pair<Network?, () -> Unit> {
        val wifi = context.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (!wifi.isWifiEnabled) wifi.isWifiEnabled = true
        val id = wifi.addNetwork(WifiConfiguration().apply { SSID = "\"$ssid\""; preSharedKey = "\"$password\"" })
        if (id < 0) throw NotFoundException()
        wifi.enableNetwork(id, true)
        val end = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < end && wifi.connectionInfo?.ssid != "\"$ssid\"") Thread.sleep(500)
        return wifiNetwork() to { wifi.removeNetwork(id); wifi.reconnect() }
    }

    /**
     * When the code was typed and there's no address: the new phone announces itself on the shared
     * network. Returns every phone that answers, usually one.
     */
    fun discover(seconds: Long = 8): List<Pair<String, Int>> {
        val nsd = context.getSystemService(NsdManager::class.java)
        val found = LinkedBlockingQueue<NsdServiceInfo>()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(type: String, error: Int) {}
            override fun onStopDiscoveryFailed(type: String, error: Int) {}
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onServiceLost(info: NsdServiceInfo) {}
            override fun onServiceFound(info: NsdServiceInfo) { found.offer(info) }
        }
        nsd.discoverServices(SERVICE, NsdManager.PROTOCOL_DNS_SD, listener)
        val out = LinkedHashSet<Pair<String, Int>>()
        val end = System.currentTimeMillis() + seconds * 1000
        try {
            while (System.currentTimeMillis() < end) {
                val info = found.poll(if (out.isEmpty()) 1000 else 300, TimeUnit.MILLISECONDS) ?: if (out.isEmpty()) continue else break
                resolve(nsd, info)?.let { out += it }
            }
        } finally {
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
        return out.toList()
    }

    @Suppress("DEPRECATION")
    private fun resolve(nsd: NsdManager, info: NsdServiceInfo): Pair<String, Int>? {
        val answer = LinkedBlockingQueue<Any>()
        nsd.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, error: Int) { answer.offer(Unit) }
            override fun onServiceResolved(info: NsdServiceInfo) { answer.offer(info) }
        })
        val r = answer.poll(3, TimeUnit.SECONDS) as? NsdServiceInfo ?: return null
        return r.host?.hostAddress?.let { it to r.port }
    }

    // ---------- cable ----------

    fun accessory(): UsbAccessory? = context.getSystemService(UsbManager::class.java)?.accessoryList
        ?.firstOrNull { it.manufacturer == UsbPackets.MANUFACTURER && it.model == UsbPackets.MODEL }

    /** Over the cable the code comes from the new phone itself: whoever holds both ends is the one allowed. */
    fun open(accessory: UsbAccessory): Pair<Line, String> {
        val usb = context.getSystemService(UsbManager::class.java)
        val fd = usb.openAccessory(accessory) ?: throw NotFoundException()
        val fin = FileInputStream(fd.fileDescriptor)
        val fout = FileOutputStream(fd.fileDescriptor)
        val code = (if (Build.VERSION.SDK_INT >= 29 && !usb.hasPermission(accessory)) null else accessory.serial) ?: throw NotFoundException()
        val line = Line(
            UsbPackets.Input { b -> try { fin.read(b) } catch (e: IOException) { -1 } },
            UsbPackets.Output { b, n -> fout.write(b, 0, n) },
        ) { fd.close() }
        return line to code
    }

    companion object { const val SERVICE = "_futuretransfer._tcp" }
}
