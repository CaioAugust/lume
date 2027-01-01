package br.com.lume

enum class TuyaRegion(val label: String, val host: String) {
    EAST_AMERICA("EUA Leste", "openapi-ueaz.tuyaus.com"),
    WEST_AMERICA("EUA Oeste", "openapi.tuyaus.com"),
    CENTRAL_EUROPE("Europa Central", "openapi.tuyaeu.com"),
    WEST_EUROPE("Europa Oeste", "openapi-weaz.tuyaeu.com"),
    CHINA("China", "openapi.tuyacn.com"),
    INDIA("Índia", "openapi.tuyain.com"),
    SINGAPORE("Singapura", "openapi-sg.iotbing.com")
}

class TuyaProject(val region: TuyaRegion, val accessId: String, val secret: String) {
    private companion object { val credential = Regex("[A-Za-z0-9_-]{1,128}") }

    init {
        require(credential.matches(accessId) && credential.matches(secret))
    }
}
