import io.github.shaonialife.carptocar.zeeho.PxcIdentity;
import io.github.shaonialife.carptocar.zeeho.PxcProtocol;
import io.github.shaonialife.carptocar.zeeho.ZeehoPorts;
import io.github.shaonialife.carptocar.zeeho.ZeehoSession;
import io.github.shaonialife.carptocar.zeeho.ZeehoDashboardProfile;
import io.github.shaonialife.carptocar.zeeho.ZeehoVideoSize;
import java.io.ByteArrayOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.io.IOException;

public final class SessionTest {
    public static void main(String[] args) throws Exception {
        run(new byte[]{0,0,0,1,0x65,0x11,0x22}, "source access unit", 1024, 480);
        run(Files.readAllBytes(Paths.get("app/src/main/assets/zeeho/diagnostic.h264")), "shipped diagnostic IDR", 1024, 480);
        run(new byte[]{0,0,0,1,0x65,0x33,0x44}, "alternate-size output", 800, 480);
    }

    private static void run(byte[] expectedNal, String label, int width, int height) throws Exception {
        try (ServerSocket announce = new ServerSocket(0)) {
            ZeehoPorts ports = new ZeehoPorts(freePort(), freePort(), freePort(), announce.getLocalPort());
            PxcIdentity identity = PxcIdentity.generate();
            AtomicReference<Throwable> fakeFailure = new AtomicReference<>();
            CountDownLatch received = new CountDownLatch(1);
            CountDownLatch releaseFake = new CountDownLatch(1);
            Thread fake = new Thread(() -> {
                try (Socket announcement = announce.accept()) {
                    announcement.setSoTimeout(3000);
                    PxcProtocol.Control initial = PxcProtocol.readControl(announcement.getInputStream());
                    check(initial.command == 0x70000010, "announcement command");
                    announcement.getOutputStream().write(PxcProtocol.control(0x70000011, 0, "{\"status\":true}".getBytes("UTF-8")));

                    try (Socket control = connect(ports.control); Socket aux = connect(ports.auxiliary); Socket video = connect(ports.video)) {
                        control.setSoTimeout(3000); aux.setSoTimeout(3000); video.setSoTimeout(3000);
                        control.getOutputStream().write(PxcProtocol.control(0x10010, 17,
                                "{\"HUName\":\"ZEEHO-TEST\",\"HUID\":\"AE5-TEST\"}".getBytes("UTF-8")));
                        PxcProtocol.Control identityReply = PxcProtocol.readControl(control.getInputStream());
                        check(identityReply.command == 0x10011 && identityReply.identifier == 17, "identity reply");
                        String json = new String(identityReply.payload, "UTF-8");
                        String encoded = jsonValue(json, "encryptedHUID");
                        check(identity.verify(Base64.getDecoder().decode(encoded), "AE5-TEST"), "identity proof");

                        control.getOutputStream().write(PxcProtocol.control(0x10450, 19, new byte[0]));
                        PxcProtocol.Control clockReply = PxcProtocol.readControl(control.getInputStream());
                        check(clockReply.command == 0x10451 && clockReply.identifier == 19, "clock reply");
                        String clockJson = new String(clockReply.payload, "UTF-8");
                        long clockMillis = numericJsonValue(clockJson, "time");
                        check(Math.abs(clockMillis - System.currentTimeMillis()) < 10_000, "clock uses epoch milliseconds");

                        control.getOutputStream().write(PxcProtocol.control(0x20000, 18, new byte[0]));
                        check(PxcProtocol.readControl(control.getInputStream()).command == 0x20001, "reverse control ACK");
                        boolean started = false;
                        for (int i = 0; i < 7; i++) {
                            PxcProtocol.Control msg = PxcProtocol.readControl(control.getInputStream());
                            if (msg.command == 0x20590) {
                                started = new String(msg.payload, "UTF-8").contains("\"control\":1");
                                break;
                            }
                        }
                        check(started, "mirror start control");

                        ByteArrayOutputStream config = new ByteArrayOutputStream();
                        PxcProtocol.write16(config, width); PxcProtocol.write16(config, height);
                        config.write(new byte[28]);
                        config.write(encoded.getBytes("US-ASCII"));
                        aux.getOutputStream().write(PxcProtocol.auxiliary(0x10, 99, config.toByteArray()));
                        PxcProtocol.Auxiliary configReply = PxcProtocol.readAuxiliary(aux.getInputStream());
                        check(configReply.command == 0x11 && configReply.token == 99, "media config response");
                        check(PxcProtocol.get32(configReply.payload, 0) == 2, "H264 codec");
                        check(PxcProtocol.get16(configReply.payload, 4) == width &&
                                PxcProtocol.get16(configReply.payload, 6) == height, "negotiated dimensions");
                        aux.getOutputStream().write(PxcProtocol.auxiliary(0x70, 100, new byte[0]));
                        check(PxcProtocol.readAuxiliary(aux.getInputStream()).command == 0x71, "media start response");
                        video.getOutputStream().write(PxcProtocol.auxiliary(0x72, 0, new byte[0]));
                        byte[] prefix = PxcProtocol.readFully(video.getInputStream(), 8);
                        byte[] size = PxcProtocol.readFully(video.getInputStream(), 4);
                        check(PxcProtocol.get32(size, 0) == expectedNal.length, "video length");
                        byte[] actual = PxcProtocol.readFully(video.getInputStream(), expectedNal.length);
                        check(java.util.Arrays.equals(actual, expectedNal), "video frame");
                        received.countDown();
                        if ("source access unit".equals(label)) releaseFake.await(3, TimeUnit.SECONDS);
                    }
                } catch (Throwable error) { fakeFailure.set(error); received.countDown(); }
            }, "fake-zeeho");
            fake.start();
            ZeehoDashboardProfile profile = new ZeehoDashboardProfile("Test", null, null,
                    "127.0.0.1", ZeehoDashboardProfile.Security.OPEN, width, height, true);
            try (ZeehoSession session = new ZeehoSession("127.0.0.1", "127.0.0.1", ports, identity, profile, System.out::println)) {
                session.start();
                check(new ZeehoVideoSize(width, height).equals(session.negotiatedVideoSize()), "session dimensions");
                session.sendH264(expectedNal);
                check(received.await(3, TimeUnit.SECONDS), "fake receiver timeout");
                if (fakeFailure.get() != null) throw new AssertionError("fake dashboard failed", fakeFailure.get());
                if ("source access unit".equals(label)) {
                    AtomicReference<Throwable> blockedFailure = new AtomicReference<>();
                    Thread blocked = new Thread(() -> {
                        try { session.sendH264(expectedNal); blockedFailure.set(new AssertionError("blocked pull returned")); }
                        catch (IOException expected) { /* abort closes the stalled video socket */ }
                    }, "blocked-video-pull");
                    blocked.start();
                    Thread.sleep(100);
                    long began = System.nanoTime();
                    session.abort();
                    blocked.join(1000);
                    releaseFake.countDown();
                    check(!blocked.isAlive(), "abort must unblock stalled video pull");
                    check(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - began) < 1000,
                            "abort must not wait for the five-second socket timeout");
                    if (blockedFailure.get() != null) throw new AssertionError("blocked pull", blockedFailure.get());
                }
            }
            fake.join(3000);
            check(!fake.isAlive(), "fake receiver terminated");
            System.out.println("SessionTest: fake-dashboard handshake and H.264 pull passed for " + label);
        }
    }

    private static Socket connect(int port) throws Exception {
        Socket socket = new Socket("127.0.0.1", port);
        socket.setTcpNoDelay(true);
        return socket;
    }

    private static int freePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0)) { return socket.getLocalPort(); }
    }

    private static String jsonValue(String json, String key) {
        String needle = "\"" + key + "\":\"";
        int start = json.indexOf(needle);
        if (start < 0) throw new AssertionError("missing " + key);
        start += needle.length();
        return json.substring(start, json.indexOf('"', start));
    }

    private static long numericJsonValue(String json, String key) {
        String needle = "\"" + key + "\":";
        int start = json.indexOf(needle);
        if (start < 0) throw new AssertionError("missing " + key);
        start += needle.length();
        int end = start;
        while (end < json.length() && Character.isDigit(json.charAt(end))) end++;
        return Long.parseLong(json.substring(start, end));
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
