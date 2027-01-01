package br.com.lume

import java.io.*
import java.net.Inet4Address
import java.net.InetAddress
import java.security.MessageDigest
import javax.net.ssl.SSLSocket
import org.json.JSONObject

const val LUME_PORT = 43568

fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    .joinToString("") { "%02X".format(it.toInt() and 255) }

fun localAddress(ip: String): InetAddress {
    require(Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(ip))
    return InetAddress.getByName(ip).also { require(it is Inet4Address && it.isSiteLocalAddress) }
}

fun SSLSocket.writeJson(data: JSONObject) {
    val bytes = data.toString().toByteArray()
    require(bytes.size <= 131072)
    DataOutputStream(outputStream).apply { writeInt(bytes.size); write(bytes); flush() }
}

fun SSLSocket.readJson(max: Int): JSONObject {
    val stream = DataInputStream(inputStream)
    val length = stream.readInt()
    require(length in 2..max)
    val bytes = ByteArray(length)
    stream.readFully(bytes)
    return JSONObject(String(bytes, Charsets.UTF_8))
}


// Pairing QR: the desk address and the full certificate fingerprint. Scanning only replaces typing;
// the code check on both screens still authorizes the phone.
fun pairingLink(ip: String, pin: String) = "lume://pair?ip=$ip&pin=$pin"
fun parsePairing(text: String): Pair<String, String>? =
    Regex("""lume://pair\?ip=(\d{1,3}(?:\.\d{1,3}){3})&pin=([0-9A-F]{64})""").matchEntire(text.trim())
        ?.destructured?.let { (ip, pin) -> ip to pin }
