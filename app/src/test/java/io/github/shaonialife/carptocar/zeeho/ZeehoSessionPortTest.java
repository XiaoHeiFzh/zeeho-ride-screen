package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import java.net.BindException;
import java.net.InetAddress;
import java.net.ServerSocket;

import static org.junit.Assert.*;

public class ZeehoSessionPortTest {
    @Test public void occupiedListenerNamesThePortAndClosesPartialSession() throws Exception {
        try (ServerSocket reserved = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            int port = reserved.getLocalPort();
            ZeehoSession session = new ZeehoSession("127.0.0.1", "127.0.0.2",
                new ZeehoPorts(port, port + 1, port + 2, port + 3), null, ignored -> {});
            try {
                session.start();
                fail("occupied listener must fail");
            } catch (BindException expected) {
                assertTrue(expected.getMessage().contains(Integer.toString(port)));
            } finally {
                session.close();
            }
        }
    }
}
