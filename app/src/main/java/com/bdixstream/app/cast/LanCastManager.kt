package com.bdixstream.app.cast

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.provider.Settings
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit

enum class CastDeviceType(val label: String) {
    DLNA_TV("Smart TV / DLNA"),
    GOOGLE_CAST("Chromecast / Android TV")
}

@Immutable
data class CastDevice(
    val id: String,
    val name: String,
    val host: String,
    val type: CastDeviceType,
    val avTransportControlUrl: String? = null
)

@Immutable
data class CastUiState(
    val isDiscovering: Boolean = false,
    val devices: List<CastDevice> = emptyList(),
    val connectedDevice: CastDevice? = null,
    val activeCastTitle: String? = null,
    val statusMessage: String? = null
)

/**
 * Discovers LAN Smart TVs (UPnP / DLNA MediaRenderer via SSDP) and Chromecast / Android TV
 * devices (via NSD `_googlecast._tcp.`), supports direct DLNA AVTransport casting, Android
 * System Cast / Wireless Display, and External Cast app handoff.
 */
class LanCastManager(
    private val context: Context,
    private val baseClient: OkHttpClient
) {
    private val _state = MutableStateFlow(CastUiState())
    val state: StateFlow<CastUiState> = _state.asStateFlow()

    private val client: OkHttpClient by lazy {
        baseClient.newBuilder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    suspend fun discoverDevices() = withContext(Dispatchers.IO) {
        _state.value = _state.value.copy(
            isDiscovering = true,
            statusMessage = "Scanning Wi-Fi for Smart TVs & Cast devices..."
        )

        val found = linkedMapOf<String, CastDevice>()

        // 1. Discover Chromecast / Android TV via NSD (_googlecast._tcp.)
        discoverGoogleCastNsd(found)

        // 2. Discover Smart TVs / DLNA MediaRenderers via SSDP M-SEARCH
        discoverDlnaSsdp(found)

        val list = found.values.toList()
        _state.value = _state.value.copy(
            isDiscovering = false,
            devices = list,
            statusMessage = if (list.isEmpty()) {
                "No LAN TVs found. Ensure TV & phone share the same Wi-Fi, or use Wireless Display below."
            } else {
                "Found ${list.size} TV / Cast device${if (list.size == 1) "" else "s"} on Wi-Fi"
            }
        )
    }

    fun selectDevice(device: CastDevice?) {
        _state.value = _state.value.copy(
            connectedDevice = device,
            statusMessage = if (device != null) "Selected ${device.name}" else "Disconnected"
        )
    }

    suspend fun castMedia(
        device: CastDevice,
        title: String,
        streamUrl: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (device.type == CastDeviceType.DLNA_TV && !device.avTransportControlUrl.isNullOrBlank()) {
            val ok = sendDlnaSetAndPlay(device.avTransportControlUrl, title, streamUrl)
            _state.value = _state.value.copy(
                connectedDevice = if (ok) device else _state.value.connectedDevice,
                activeCastTitle = if (ok) title else _state.value.activeCastTitle,
                statusMessage = if (ok) "Casting \"$title\" to ${device.name}" else "TV rejected stream — try Wireless Display or External Caster"
            )
            return@withContext ok
        }

        // For Google Cast devices without Play Services Cast SDK receiver ID, guide via System Cast / External Caster
        _state.value = _state.value.copy(
            connectedDevice = device,
            activeCastTitle = title,
            statusMessage = "${device.name} detected — tap System Cast or External Caster to play on TV"
        )
        false
    }

    suspend fun stopCasting() = withContext(Dispatchers.IO) {
        val controlUrl = _state.value.connectedDevice?.avTransportControlUrl
        if (!controlUrl.isNullOrBlank()) {
            sendDlnaSimpleAction(controlUrl, "Stop")
        }
        _state.value = _state.value.copy(
            connectedDevice = null,
            activeCastTitle = null,
            statusMessage = "Cast stopped"
        )
    }

    fun openAndroidSystemCast(activityContext: Context) {
        val intent = Intent(Settings.ACTION_CAST_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { activityContext.startActivity(intent) }
            .onFailure {
                runCatching {
                    activityContext.startActivity(
                        Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
    }

    fun openExternalCastApp(activityContext: Context, title: String, streamUrl: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(streamUrl), "video/*")
            putExtra("title", title)
            putExtra(Intent.EXTRA_TITLE, title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Cast \"$title\" with...")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { activityContext.startActivity(chooser) }
    }

    private fun discoverGoogleCastNsd(out: MutableMap<String, CastDevice>) {
        val nsd = runCatching { context.getSystemService(Context.NSD_SERVICE) as? NsdManager }.getOrNull() ?: return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                val cleanName = serviceInfo.serviceName.ifBlank { "Chromecast Device" }
                val id = "cast_${cleanName.lowercase()}"
                synchronized(out) {
                    out[id] = CastDevice(
                        id = id,
                        name = cleanName,
                        host = serviceInfo.serviceType,
                        type = CastDeviceType.GOOGLE_CAST
                    )
                }
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        runCatching {
            nsd.discoverServices("_googlecast._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
            Thread.sleep(1200L)
            nsd.stopServiceDiscovery(listener)
        }
    }

    private fun discoverDlnaSsdp(out: MutableMap<String, CastDevice>) {
        val wifi = runCatching {
            context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        }.getOrNull()
        val multicastLock = runCatching { wifi?.createMulticastLock("bdix_ssdp")?.apply { acquire() } }.getOrNull()

        val locations = linkedSetOf<String>()
        try {
            DatagramSocket().use { socket ->
                socket.soTimeout = 1300
                val msg = (
                    "M-SEARCH * HTTP/1.1\r\n" +
                        "HOST: 239.255.255.250:1900\r\n" +
                        "MAN: \"ssdp:discover\"\r\n" +
                        "MX: 1\r\n" +
                        "ST: urn:schemas-upnp-org:service:AVTransport:1\r\n\r\n"
                    ).toByteArray(Charsets.UTF_8)
                val packet = DatagramPacket(msg, msg.size, InetAddress.getByName("239.255.255.250"), 1900)
                socket.send(packet)

                val recvBuf = ByteArray(2048)
                val deadline = System.currentTimeMillis() + 1500L
                while (System.currentTimeMillis() < deadline) {
                    val resp = DatagramPacket(recvBuf, recvBuf.size)
                    try {
                        socket.receive(resp)
                        val text = String(resp.data, 0, resp.length, Charsets.UTF_8)
                        val loc = text.lines()
                            .firstOrNull { it.startsWith("LOCATION:", ignoreCase = true) }
                            ?.substringAfter(":")?.trim()
                        if (!loc.isNullOrBlank()) locations += loc
                    } catch (_: Exception) {
                        break
                    }
                }
            }
        } catch (_: Exception) {
            // Multicast unavailable on cellular or restricted Wi-Fi
        } finally {
            runCatching { if (multicastLock?.isHeld == true) multicastLock.release() }
        }

        for (loc in locations.take(8)) {
            parseDlnaDescriptor(loc)?.let { dev ->
                synchronized(out) { out[dev.id] = dev }
            }
        }
    }

    private fun parseDlnaDescriptor(locationUrl: String): CastDevice? {
        return runCatching {
            val req = Request.Builder().url(locationUrl).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val xml = resp.body?.string()?.take(64 * 1024).orEmpty()
                val doc = Jsoup.parse(xml, "", org.jsoup.parser.Parser.xmlParser())
                val friendlyName = doc.selectFirst("friendlyName")?.text()?.trim() ?: "Smart TV (DLNA)"
                val service = doc.select("service").firstOrNull {
                    it.selectFirst("serviceType")?.text()?.contains("AVTransport", ignoreCase = true) == true
                } ?: return null
                val controlPath = service.selectFirst("controlURL")?.text()?.trim() ?: return null
                val baseUri = URI(locationUrl)
                val controlUrl = if (controlPath.startsWith("http", true)) {
                    controlPath
                } else {
                    val portPart = if (baseUri.port > 0) ":${baseUri.port}" else ""
                    val slashPath = if (controlPath.startsWith("/")) controlPath else "/$controlPath"
                    "${baseUri.scheme}://${baseUri.host}$portPart$slashPath"
                }
                CastDevice(
                    id = "dlna_${baseUri.host}_${friendlyName.hashCode()}",
                    name = friendlyName,
                    host = baseUri.host ?: locationUrl,
                    type = CastDeviceType.DLNA_TV,
                    avTransportControlUrl = controlUrl
                )
            }
        }.getOrNull()
    }

    private fun sendDlnaSetAndPlay(controlUrl: String, title: String, streamUrl: String): Boolean {
        val escapedUrl = escapeXml(streamUrl)
        val escapedTitle = escapeXml(title)
        val didl = escapeXml(
            """<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/"><item id="0" parentID="-1" restricted="1"><dc:title>$escapedTitle</dc:title><upnp:class>object.item.videoItem</upnp:class><res protocolInfo="http-get:*:video/*:*">$escapedUrl</res></item></DIDL-Lite>"""
        )
        val setBody = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:SetAVTransportURI xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
      <CurrentURI>$escapedUrl</CurrentURI>
      <CurrentURIMetaData>$didl</CurrentURIMetaData>
    </u:SetAVTransportURI>
  </s:Body>
</s:Envelope>"""

        val setOk = postSoap(controlUrl, "SetAVTransportURI", setBody)
        if (!setOk) return false
        return sendDlnaPlay(controlUrl)
    }

    private fun sendDlnaPlay(controlUrl: String): Boolean {
        val body = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:Play xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
      <Speed>1</Speed>
    </u:Play>
  </s:Body>
</s:Envelope>"""
        return postSoap(controlUrl, "Play", body)
    }

    private fun sendDlnaSimpleAction(controlUrl: String, action: String): Boolean {
        val body = """<?xml version="1.0" encoding="utf-8"?>
<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
  <s:Body>
    <u:$action xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
      <InstanceID>0</InstanceID>
    </u:$action>
  </s:Body>
</s:Envelope>"""
        return postSoap(controlUrl, action, body)
    }

    private fun postSoap(controlUrl: String, action: String, xmlBody: String): Boolean {
        return runCatching {
            val req = Request.Builder()
                .url(controlUrl)
                .header("SOAPACTION", "\"urn:schemas-upnp-org:service:AVTransport:1#$action\"")
                .post(xmlBody.toRequestBody("text/xml; charset=\"utf-8\"".toMediaType()))
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
