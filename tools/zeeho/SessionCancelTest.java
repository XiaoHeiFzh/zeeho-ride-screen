import io.github.shaonialife.carptocar.zeeho.PxcIdentity;
import io.github.shaonialife.carptocar.zeeho.PxcProtocol;
import io.github.shaonialife.carptocar.zeeho.ZeehoPorts;
import io.github.shaonialife.carptocar.zeeho.ZeehoSession;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** User cancellation must release fixed PXC listeners even during a stalled handshake. */
public final class SessionCancelTest {
    public static void main(String[] args) throws Exception {
        try (ServerSocket announce = new ServerSocket(0)) {
            ZeehoPorts ports = new ZeehoPorts(freePort(), freePort(), freePort(), announce.getLocalPort());
            CountDownLatch announced = new CountDownLatch(1);
            AtomicReference<Throwable> startFailure = new AtomicReference<>();
            Thread fake = new Thread(() -> {
                try (Socket socket = announce.accept()) {
                    PxcProtocol.readControl(socket.getInputStream());
                    socket.getOutputStream().write(PxcProtocol.control(0x70000011, 0,
                            "{\"status\":true}".getBytes("UTF-8")));
                    announced.countDown();
                } catch (Exception error) { startFailure.set(error); announced.countDown(); }
            }, "fake-cancel-dashboard");
            fake.start();
            ZeehoSession session = new ZeehoSession("127.0.0.1", "127.0.0.1", ports,
                    PxcIdentity.generate(), value -> {});
            Thread starter = new Thread(() -> {
                try { session.start(); startFailure.set(new AssertionError("cancelled start succeeded")); }
                catch (IOException expected) { /* cancellation interrupts handshake */ }
            }, "pxc-cancel-starter");
            starter.start();
            if (!announced.await(3, TimeUnit.SECONDS)) throw new AssertionError("announcement not received");
            long began = System.nanoTime();
            session.abort();
            starter.join(1000);
            if (starter.isAlive()) throw new AssertionError("stalled handshake survived cancellation");
            if (TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began) > 1000)
                throw new AssertionError("cancellation took too long");
            fake.join(1000);
            if (startFailure.get() != null) throw new AssertionError("session failure", startFailure.get());
            try (ServerSocket control = bind(ports.control);
                 ServerSocket auxiliary = bind(ports.auxiliary);
                 ServerSocket video = bind(ports.video)) {
                System.out.println("SessionCancelTest: cancelled handshake releases all PXC listeners");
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
