package io.github.shaonialife.carptocar.zeeho;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Phone-side PXC session for the known ZEEHO display family, adapted from CarWithin (AGPL-3.0). */
public final class ZeehoSession implements AutoCloseable {
    private static final AtomicLong NEXT_SESSION_NUMBER = new AtomicLong();
    public interface SocketBinder { void bind(Socket socket) throws IOException; }
    private final long sessionNumber = NEXT_SESSION_NUMBER.incrementAndGet();
    private final String localIp, targetIp;
    private final ZeehoPorts ports;
    private final PxcIdentity identity;
    private final ZeehoDashboardProfile profile;
    private final Consumer<String> log;
    private final SocketBinder socketBinder;
    private final List<AutoCloseable> resources = new ArrayList<>();
    private final Object state = new Object();
    private final AtomicReference<IOException> failure = new AtomicReference<>();
    private final AtomicBoolean gracefulCloseStarted = new AtomicBoolean();
    private volatile boolean closed, signed, configured, started, reverseReady, videoReady;
    private volatile Socket video, reverseControl;
    private volatile byte[] signature;
    private volatile ZeehoVideoSize negotiatedVideoSize;
    private volatile String huid;
    private boolean firstVideo = true;
    private volatile long lastVideoPullAt, lastVideoWriteAt, lastAuxiliaryAt, lastHeartbeatAt;

    public ZeehoSession(String localIp, String targetIp, ZeehoPorts ports, PxcIdentity identity, Consumer<String> log) {
        this(localIp, targetIp, ports, identity, new ZeehoDashboardProfile("AE5i Pro", null, null,
                targetIp, ZeehoDashboardProfile.Security.OPEN), log, socket -> {});
    }

    public ZeehoSession(String localIp, String targetIp, ZeehoPorts ports, PxcIdentity identity,
                        Consumer<String> log, SocketBinder socketBinder) {
        this(localIp, targetIp, ports, identity, new ZeehoDashboardProfile("AE5i Pro", null, null,
                targetIp, ZeehoDashboardProfile.Security.OPEN), log, socketBinder);
    }

    public ZeehoSession(String localIp, String targetIp, ZeehoPorts ports, PxcIdentity identity,
                        ZeehoDashboardProfile profile, Consumer<String> log) {
        this(localIp, targetIp, ports, identity, profile, log, socket -> {});
    }

    public ZeehoSession(String localIp, String targetIp, ZeehoPorts ports, PxcIdentity identity,
                        ZeehoDashboardProfile profile, Consumer<String> log, SocketBinder socketBinder) {
        this.localIp = localIp; this.targetIp = targetIp; this.ports = ports; this.identity = identity;
        this.profile = profile; this.log = log; this.socketBinder = socketBinder;
    }

    public ZeehoVideoSize negotiatedVideoSize() { return negotiatedVideoSize; }

    public void start() throws IOException {
        try {
            listen(ports.control, this::controlLoop);
            listen(ports.auxiliary, this::auxiliaryLoop);
            listen(ports.video, socket -> {
                video = socket; videoReady = true; signal();
                log.accept("PXC 会话 " + sessionNumber + " 视频通道已接入");
            });
            log.accept("PXC listeners ready");
            Socket announce = new Socket();
            track(announce);
            socketBinder.bind(announce);
            announce.bind(new InetSocketAddress(InetAddress.getByName(localIp), 0));
            announce.connect(new InetSocketAddress(targetIp, ports.announcement), 3000);
            announce.setSoTimeout(3000);
            announce.getOutputStream().write(PxcProtocol.control(0x70000010, 0,
                    PxcJson.encode("phoneType", "iOS", "packageName", "io.github.shaonialife.carptocar")));
            PxcProtocol.Control reply = PxcProtocol.readControl(announce.getInputStream());
            if (reply.command != 0x70000011 || !PxcJson.booleanField(reply.payload, "status")) throw new IOException("dashboard rejected announcement");
            log.accept("PXC 会话 " + sessionNumber + " 公告已获仪表确认，等待控制/媒体通道");
            announce.close();
            long deadline = System.currentTimeMillis() + 20000;
            synchronized (state) {
                while (!closed && failure.get() == null && !(signed && configured && started && reverseReady && videoReady)) {
                    long remaining = deadline - System.currentTimeMillis();
                    if (remaining <= 0) throw new SocketTimeoutException("dashboard did not complete media handshake: " + handshakeState());
                    try { state.wait(remaining); } catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new IOException("interrupted", error); }
                }
            }
            check();
            log.accept("PXC media session ready");
        } catch (IOException error) {
            log.accept("PXC 会话 " + sessionNumber + " 建立失败：" + error.getClass().getSimpleName() +
                    " · " + error.getMessage());
            close(); throw error;
        }
    }

    private String handshakeState() {
        return "identity=" + signed + ", reverse=" + reverseReady + ", config=" + configured +
                ", mediaStart=" + started + ", videoSocket=" + videoReady;
    }

    /** One dashboard request pulls one access unit; call off the Android UI thread. */
    public synchronized void sendH264(byte[] accessUnit) throws IOException {
        check();
        Socket socket = video;
        if (!started || socket == null) throw new IOException("video channel not ready");
        try { socket.setSoTimeout(5000); }
        catch (IOException error) { throw new IOException("PXC video socket setup: " + error.getMessage(), error); }
        PxcProtocol.Auxiliary request;
        try { request = PxcProtocol.readAuxiliary(socket.getInputStream()); }
        catch (IOException error) { throw new IOException("PXC video pull: " + error.getMessage(), error); }
        if (request.command != 0x72 || request.payload.length != 0) throw new IOException("invalid video pull request");
        lastVideoPullAt = System.currentTimeMillis();
        try { socket.getOutputStream().write(PxcProtocol.h264(accessUnit, firstVideo)); }
        catch (IOException error) { throw new IOException("PXC video write: " + error.getMessage(), error); }
        lastVideoWriteAt = System.currentTimeMillis();
        firstVideo = false;
    }

    private interface Handler { void handle(Socket socket) throws IOException; }

    private void listen(int port, Handler handler) throws IOException {
        ServerSocket listener = new ServerSocket();
        listener.setReuseAddress(true);
        try { listener.bind(new InetSocketAddress(InetAddress.getByName(localIp), port)); }
        catch (BindException error) {
            listener.close();
            log.accept("PXC 会话 " + sessionNumber + " 监听绑定失败：端口=" + port + "，原始错误=" + error.getMessage() +
                    "，本机直连地址状态=" + localAddressState(localIp));
            BindException explained = new BindException("PXC 本机端口 " + port + " 绑定失败");
            explained.initCause(error);
            throw explained;
        }
        track(listener);
        log.accept("PXC 会话 " + sessionNumber + " 监听已绑定：端口=" + port);
        Thread worker = new Thread(() -> {
            try {
                while (!closed) {
                    Socket socket = listener.accept();
                    if (!socket.getInetAddress().getHostAddress().equals(targetIp)) { socket.close(); continue; }
                    track(socket);
                    log.accept("PXC 会话 " + sessionNumber + " 通道已接入：端口=" + port);
                    socket.setTcpNoDelay(true);
                    Thread channel = new Thread(() -> {
                        try { handler.handle(socket); }
                        catch (IOException error) {
                            if (!closed) fail(new IOException("PXC channel " + port + ": " + error.getMessage(), error));
                        }
                    }, "pxc-channel-" + port);
                    channel.setDaemon(true); channel.start();
                }
            } catch (IOException error) {
                if (!closed) fail(new IOException("PXC listener " + port + ": " + error.getMessage(), error));
            }
        }, "pxc-listen-" + port);
        worker.setDaemon(true); worker.start();
    }

    private static String localAddressState(String localIp) {
        try {
            NetworkInterface network = NetworkInterface.getByInetAddress(InetAddress.getByName(localIp));
            if (network == null) return "地址已不在本机接口上";
            return "接口=" + network.getName() + "，已启用=" + network.isUp();
        } catch (Exception error) {
            return "查询失败(" + error.getClass().getSimpleName() + ": " + error.getMessage() + ")";
        }
    }

    private void controlLoop(Socket socket) throws IOException {
        while (!closed) {
            PxcProtocol.Control request = PxcProtocol.readControl(socket.getInputStream());
            int command = request.command;
            switch (command) {
                case 0x10010: {
                    String name = PxcJson.stringField(request.payload, "HUName");
                    String id = PxcJson.stringField(request.payload, "HUID");
                    if (name.isEmpty() || name.length() > 128 || name.equals("TL-DASH-V2") || id.isEmpty()) throw new IOException("unsupported dashboard identity");
                    huid = id; signature = identity.sign(id);
                    // Compatibility identity used by the observed PXC handshake. These values
                    // are protocol fields, not the phone/model shown in the app UI. Do not
                    // substitute Build.MODEL without a real dashboard regression test.
                    reply(socket, request, PxcJson.encode(
                            "pxcVersion", "1.0.2", "phoneUUID", identity.phoneId,
                            "phoneBrand", "iPhone", "phoneModel", "Honor WIN RT",
                            "phoneOsVersion", "Android", "phoneOs", "iOS",
                            "package", "io.github.shaonialife.carptocar", "versionCode", 1,
                            "token", 0, "pubkey", identity.publicKeyBase64(),
                            "encryptedHUID", Base64.getEncoder().encodeToString(signature),
                            "bluetoothName", "", "supportH264IFrame", true,
                            "supportFunction", 128, "mirrorRequestReconnect", true));
                    signed = true; signal(); log.accept("PXC 会话 " + sessionNumber + " 身份已确认"); continue;
                }
                case 0x20000:
                    reply(socket, request, new byte[0]);
                    sendControl(socket, 0x204c0, 1, PxcJson.encode("state", 0, "msg", ""));
                    sendControl(socket, 0x20020, 2, display(2));
                    sendControl(socket, 0x20030, 3, display(1));
                    sendControl(socket, 0x20050, 4, new byte[0]);
                    sendControl(socket, 0x205a0, 5, PxcJson.encode("isMaskVisible", false));
                    sendControl(socket, 0x20590, 6, PxcJson.encode("control", 1));
                    reverseControl = socket; reverseReady = true; signal();
                    log.accept("PXC 会话 " + sessionNumber + " 反向控制通道已就绪");
                    startHeartbeat(socket);
                    continue;
                case 0x10450: {
                    long now = System.currentTimeMillis();
                    reply(socket, request, PxcJson.encode("time", now, "currentTime", now + java.util.TimeZone.getDefault().getOffset(now),
                            "currentTimeZone", java.util.TimeZone.getDefault().getID()));
                    continue;
                }
                case 0x20021: case 0x20031: case 0x204c1: case 0x20491:
                case 0x20051: case 0x20591: case 0x205a1: case 0x70000001:
                case 0x80000010: continue;
                case 0x10000: case 0x10740: case 0x10040: case 0x70000000:
                case 0x10690: case 0x10780: case 0x103e0:
                    reply(socket, request, new byte[0]); continue;
                default: throw new IOException(String.format("unsupported PXC command 0x%08x", command));
            }
        }
    }

    private byte[] display(int mode) {
        return PxcJson.encode("displayRotation", 0, "width", mode == 2 ? profile.height : profile.width,
                "height", mode == 2 ? profile.width : profile.height, "enableAccessibility", false,
                "enableAOAHid", false, "mode", mode);
    }

    private void auxiliaryLoop(Socket socket) throws IOException {
        while (!closed) {
            PxcProtocol.Auxiliary request = PxcProtocol.readAuxiliary(socket.getInputStream());
            lastAuxiliaryAt = System.currentTimeMillis();
            ByteArrayOutputStream payload = new ByteArrayOutputStream();
            int response;
            switch (request.command) {
                case 0x10:
                    if (request.payload.length < 32) {
                        throw new IOException("invalid dashboard video request");
                    }
                    ZeehoVideoSize requested = ZeehoVideoSize.negotiate(profile,
                            PxcProtocol.get16(request.payload, 0), PxcProtocol.get16(request.payload, 2));
                    if (requested == null) {
                        throw new IOException("unsupported dashboard video size");
                    }
                    long deadline = System.currentTimeMillis() + 5000;
                    synchronized (state) {
                        while (!signed && !closed && System.currentTimeMillis() < deadline) {
                            try { state.wait(deadline - System.currentTimeMillis()); }
                            catch (InterruptedException error) { Thread.currentThread().interrupt(); throw new IOException(error); }
                        }
                    }
                    byte[] echoed;
                    try { echoed = Base64.getMimeDecoder().decode(new String(request.payload, 32,
                            request.payload.length - 32, StandardCharsets.US_ASCII)); }
                    catch (IllegalArgumentException error) { throw new IOException("invalid identity echo", error); }
                    if (!java.util.Arrays.equals(echoed, signature) || !identity.verify(echoed, huid)) throw new IOException("identity echo mismatch");
                    PxcProtocol.write32(payload, 2); PxcProtocol.write16(payload, requested.width);
                    PxcProtocol.write16(payload, requested.height);
                    negotiatedVideoSize = requested;
                    response = 0x11; configured = true; signal();
                    log.accept("PXC 会话 " + sessionNumber + " 视频参数已确认：" + requested.width + "×" + requested.height);
                    break;
                case 0x70:
                    if (!configured) throw new IOException("media start before config");
                    response = 0x71; started = true; signal();
                    log.accept("PXC 会话 " + sessionNumber + " 媒体启动请求已收到");
                    break;
                case 0x40: response = 0x41; break;
                case 0x30:
                    response = 0x31; PxcProtocol.write32(payload, 5002); PxcProtocol.write32(payload, 1); break;
                case 0x60:
                    response = 0x61; payload.write(PxcJson.encode("supportFunction", 0)); break;
                case 0x20: continue;
                default: response = 0x7f02;
            }
            socket.getOutputStream().write(PxcProtocol.auxiliary(response, request.token, payload.toByteArray()));
        }
    }

    private void startHeartbeat(Socket socket) {
        Thread worker = new Thread(() -> {
            int identifier = 7;
            while (!closed) {
                try {
                    Thread.sleep(2000);
                    sendControl(socket, 0x70000000, identifier++, new byte[0]);
                    lastHeartbeatAt = System.currentTimeMillis();
                }
                catch (InterruptedException error) { Thread.currentThread().interrupt(); return; }
                catch (IOException error) { if (!closed) fail(error); return; }
            }
        }, "pxc-heartbeat");
        worker.setDaemon(true); worker.start();
    }

    private void reply(Socket socket, PxcProtocol.Control request, byte[] payload) throws IOException {
        sendControl(socket, request.command + 1, request.identifier, payload);
    }

    private void sendControl(Socket socket, int command, int identifier, byte[] payload) throws IOException {
        synchronized (socket) { socket.getOutputStream().write(PxcProtocol.control(command, identifier, payload)); }
    }

    private void check() throws IOException {
        if (failure.get() != null) throw failure.get();
        if (closed) throw new IOException("PXC session closed");
    }

    private void fail(IOException error) {
        if (failure.compareAndSet(null, error)) {
            long now = System.currentTimeMillis();
            log.accept("PXC 通道异常：" + error.getClass().getSimpleName() + " · " + error.getMessage() +
                    "；最近视频请求=" + age(now, lastVideoPullAt) +
                    "，视频发送=" + age(now, lastVideoWriteAt) +
                    "，辅助报文=" + age(now, lastAuxiliaryAt) +
                    "，心跳发送=" + age(now, lastHeartbeatAt));
            signal(); close();
        }
    }
    private static String age(long now, long at) {
        return at == 0 ? "未发生" : Math.max(0, now - at) / 1000 + "秒前";
    }
    private void signal() { synchronized (state) { state.notifyAll(); } }
    private void track(AutoCloseable resource) throws IOException {
        synchronized (resources) {
            if (!closed) { resources.add(resource); return; }
        }
        try { resource.close(); } catch (Exception ignored) {}
        throw new IOException("PXC session closed");
    }

    /** User cancellation closes sockets first so a blocked pull or handshake cannot hold fixed ports. */
    public void abort() {
        closed = true; signal();
        List<String> listeners = new ArrayList<>();
        synchronized (resources) {
            for (AutoCloseable resource : resources) {
                int port = resource instanceof ServerSocket ? ((ServerSocket) resource).getLocalPort() : -1;
                try { resource.close(); } catch (Exception ignored) {}
                if (port >= 0) listeners.add(port + ":" + ((ServerSocket) resource).isClosed());
            }
            resources.clear();
        }
        if (!listeners.isEmpty()) log.accept("PXC 会话 " + sessionNumber + " 监听释放：端口及已关闭=" + listeners);
    }

    @Override public void close() {
        if (closed || !gracefulCloseStarted.compareAndSet(false, true)) { abort(); return; }
        try {
            Socket reverse = reverseControl;
            if (reverse != null && reverse.isConnected() && !reverse.isClosed()) {
                try { sendControl(reverse, 0x20590, -1, PxcJson.encode("control", 0)); } catch (IOException ignored) {}
            }
        } finally {
            abort();
        }
    }
}
