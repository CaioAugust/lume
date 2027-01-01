package br.com.lume

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TuyaCloudTest {
    @Test fun signsTokenAndCommandPayload() {
        val tokenSign = tuyaSignature("fixture-secret", "fixture-id", null, "1730000000000",
            "GET", "/v1.0/token?grant_type=1", "")
        val cmdSign = tuyaSignature("fixture-secret", "fixture-id", "fixture-token", "1730000000000",
            "POST", "/v1.0/iot-03/devices/sample-device/commands", """{"commands":[{"code":"switch_1","value":true}]}""")
        assertEquals("B6BDAB73923E473FA7345CAA6B8131AA56F85308E2F813C4C42EC7DD86659E27", tokenSign)
        assertEquals("656B01CF7755F8CC60A27988D64F943E29CD519B514B4A1A38356F796669AA1A", cmdSign)
    }

    @Test fun preservesLegacyDeviceNameAndIdentity() {
        val saved = JSONObject("""{"id":"saved-123","name":"Luz da sala","deviceId":"lamp-1",
            "address":"192.168.0.50","protocol":"3.3","switchDp":20,"key":"fixture-encrypted"}""")
        val device = TuyaDevice.fromJson(saved)
        assertEquals(TuyaDevice("saved-123", "Luz da sala", "lamp-1", null), device)
        assertFalse(device.json().has("key"))
        assertFalse(device.json().has("address"))
    }

    @Test fun readsPaginatedAccountWithoutUsingLocalKeys() {
        val client = fakeCloud { request ->
            when (request.url.encodedPath) {
                "/v1.0/token" -> token("session")
                "/v1.0/iot-01/associated-users/devices" -> {
                    assertEquals("openapi-ueaz.tuyaus.com", request.url.host)
                    assertEquals("session", request.header("access_token"))
                    if (request.url.queryParameter("last_row_key") == null) {
                        """{"success":true,"result":{"has_more":true,"last_row_key":"p+1","devices":[{"id":"lamp-1","name":"Luz","online":true}]}}"""
                    } else {
                        assertEquals("p+1", request.url.queryParameter("last_row_key"))
                        assertEquals("last_row_key=p%2B1&size=50", request.url.encodedQuery)
                        assertEquals(tuyaSignature("fixture-secret", "fixture-id", "session", request.header("t")!!,
                            "GET", "/v1.0/iot-01/associated-users/devices?last_row_key=p+1&size=50", ""), request.header("sign"))
                        """{"success":true,"result":{"has_more":false,"devices":[{"id":"plug-2","name":"Tomada","online":false}]}}"""
                    }
                }
                else -> error("Unexpected request")
            }
        }
        assertEquals(listOf(TuyaLinked("lamp-1", "Luz", true), TuyaLinked("plug-2", "Tomada", false)), client.devices())
    }

    @Test fun usesWritableSwitchesAndRenewsAnExpiredToken() {
        var tokenCalls = 0
        var commandCalls = 0
        val client = fakeCloud { request ->
            when (request.url.encodedPath.substringAfterLast('/')) {
                "token" -> token("session-${++tokenCalls}")
                "functions" -> """{"success":true,"result":{"functions":[
                    {"code":"child_lock","type":"Boolean"},{"code":"switch_siren","type":"Boolean"},
                    {"code":"switch_1","type":"Boolean","name":"Canal 1"},{"code":"switch_led","type":"Integer"}]}}"""
                "status" -> """{"success":true,"result":[{"code":"switch_1","value":false}]}"""
                "commands" -> {
                    commandCalls++
                    val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
                    assertEquals("""{"commands":[{"code":"switch_1","value":true}]}""", body)
                    if (commandCalls == 1) {
                        assertEquals("session-1", request.header("access_token"))
                        """{"success":false,"code":1010}"""
                    } else {
                        assertEquals("session-2", request.header("access_token"))
                        """{"success":true,"result":true}"""
                    }
                }
                else -> error("Unexpected request")
            }
        }
        assertEquals(listOf(TuyaSwitch("switch_1", "Canal 1")), client.switches("plug-2"))
        assertEquals(false, client.state("plug-2", "switch_1"))
        assertTrue(client.setPower("plug-2", "switch_1", true))
        assertEquals(2, tokenCalls)
        assertEquals(2, commandCalls)
    }

    private fun token(value: String) = """{"success":true,"result":{"access_token":"$value","expire_time":7200}}"""

    private fun fakeCloud(reply: (Request) -> String): TuyaCloud {
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(reply(request).toResponseBody("application/json".toMediaType())).build()
        }.build()
        return TuyaCloud(TuyaProject(TuyaRegion.EAST_AMERICA, "fixture-id", "fixture-secret"), transport)
    }
}
