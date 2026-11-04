package com.hollow.app

import com.hollow.app.isolation.model.DeviceProfilePreset
import com.hollow.app.isolation.model.VpnProtocol
import com.hollow.app.isolation.model.VpnProxyPresets
import com.hollow.app.isolation.util.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun vlessUriParsesCorrectly() {
        val uri = "vless://49c0aac1-5e05-4f04-b624-248fc59e03c4@54.169.200.246:41688?security=reality&encryption=none&pbk=srwIElIGTPs0kshpN1vvPsn4wixV_pLd56y_v9m0sTk&headerType=none&fp=chrome&type=tcp&flow=xtls-rprx-vision&sni=www.intel.com&sid=7f342137c20387#SingaporeNode"
        val server = VpnProxyPresets.parseUri(uri)
        assertNotNull(server)
        assertEquals(VpnProtocol.VLESS, server!!.protocol)
        assertEquals("54.169.200.246", server.host)
        assertEquals(41688, server.port)
        assertEquals("reality", server.security)
        assertEquals("xtls-rprx-vision", server.flow)
        assertEquals("www.intel.com", server.sni)
    }

    @Test
    fun deviceProfilePresetsContainValidHardwareValues() {
        for (preset in DeviceProfilePreset.entries) {
            assertTrue(preset.brand.isNotBlank())
            assertTrue(preset.model.isNotBlank())
        }
    }

    @Test
    fun formatBytesProducesReadableSizes() {
        assertEquals("0 B", formatBytes(0))
        assertTrue(formatBytes(1024 * 1024).contains("MB"))
    }
}
