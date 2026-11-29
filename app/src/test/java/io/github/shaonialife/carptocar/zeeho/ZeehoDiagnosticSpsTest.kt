package io.github.shaonialife.carptocar.zeeho

import io.github.shaonialife.carptocar.video.H264Sps
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Paths

/** The actual shipped diagnostic IDR must agree with the app's SPS parser. */
class ZeehoDiagnosticSpsTest {
    @Test fun `shipped diagnostic frame has target visible dimensions`() {
        val modulePath = Paths.get("src/main/assets/zeeho/diagnostic.h264")
        val rootPath = Paths.get("app/src/main/assets/zeeho/diagnostic.h264")
        val frame = Files.readAllBytes(if (Files.exists(modulePath)) modulePath else rootPath)
        assertEquals(1024 to 480, H264Sps.parseAnnexB(frame))
    }
}
