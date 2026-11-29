import io.github.shaonialife.carptocar.zeeho.PxcIdentity;
import io.github.shaonialife.carptocar.zeeho.PxcProtocol;
import io.github.shaonialife.carptocar.zeeho.ZeehoPorts;
import io.github.shaonialife.carptocar.zeeho.ZeehoSession;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;

public final class SessionFailureTest {
    public static void main(String[] args) throws Exception {
        try (ServerSocket announce = new ServerSocket(0)) {
            ZeehoPorts ports = new ZeehoPorts(freePort(), freePort(), freePort(), announce.getLocalPort());
            Thread fake = new Thread(() -> {
                try (Socket connection = announce.accept()) {
                    PxcProtocol.readControl(connection.getInputStream());
                    connection.getOutputStream().write(PxcProtocol.control(0x70000011, 0, "{\"status\":false}".getBytes("UTF-8")));
                } catch (Exception error) { throw new RuntimeException(error); }
            });
            fake.start();
            try (ZeehoSession session = new ZeehoSession("127.0.0.1", "127.0.0.1", ports, PxcIdentity.generate(), value -> {})) {
                try { session.start(); throw new AssertionError("rejection was accepted"); }
                catch (IOException expected) { /* rejected during announcement */ }
            }
            fake.join(3000);
            try (ServerSocket control = bind(ports.control);
                 ServerSocket aux = bind(ports.auxiliary);
                 ServerSocket video = bind(ports.video)) {
                System.out.println("SessionFailureTest: rejection closes all three listeners");
            }
        }
    }
    private static ServerSocket bind(int port) throws Exception {
        ServerSocket socket = new ServerSocket(); socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress("127.0.0.1", port)); return socket;
    }
    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) { return socket.getLocalPort(); }
    }
}
