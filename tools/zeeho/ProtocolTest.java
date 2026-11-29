import io.github.shaonialife.carptocar.zeeho.PxcIdentity;
import io.github.shaonialife.carptocar.zeeho.PxcProtocol;
import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.util.Arrays;

public final class ProtocolTest {
    public static void main(String[] args) throws Exception {
        byte[] body = "abc".getBytes("UTF-8");
        byte[] control = PxcProtocol.control(0x70000010, 42, body);
        check(control.length == 19 && control[0] == 0x10 && control[4] == 19, "control header");
        PxcProtocol.Control parsed = PxcProtocol.readControl(new ByteArrayInputStream(control));
        check(parsed.command == 0x70000010 && parsed.identifier == 42 && Arrays.equals(parsed.payload, body), "control round trip");
        control[8] ^= 1;
        expectIOException(() -> PxcProtocol.readControl(new ByteArrayInputStream(control)), "bad control xor");
        expectIOException(() -> PxcProtocol.readControl(new ByteArrayInputStream(new byte[4])), "truncated header");

        byte[] aux = PxcProtocol.auxiliary(0x10, 1234, body);
        PxcProtocol.Auxiliary auxParsed = PxcProtocol.readAuxiliary(new ByteArrayInputStream(aux));
        check(auxParsed.command == 0x10 && auxParsed.token == 1234 && Arrays.equals(auxParsed.payload, body), "aux round trip");
        aux[2] = (byte) 0xff;
        aux[3] = (byte) 0xff;
        expectIOException(() -> PxcProtocol.readAuxiliary(new ByteArrayInputStream(aux)), "oversized aux");

        byte[] nal = {0,0,0,1,0x65,0x11};
        byte[] framed = PxcProtocol.h264(nal, true);
        check(framed.length == 18 && framed[8] == 6 && framed[12] == 0, "h264 prefix and length");
        expectIOException(() -> PxcProtocol.h264(new byte[] {1,2,3,4,5}, false), "bad annex b");
        byte[] threeByteStart = PxcProtocol.h264(new byte[] {0,0,1,0x65,0x11}, false);
        check(PxcProtocol.get32(threeByteStart, 0) == 6 && threeByteStart[4] == 0 && threeByteStart[7] == 1,
                "three-byte Annex B normalized");

        PxcIdentity identity = PxcIdentity.generate();
        byte[] signature = identity.sign("AE5-TEST");
        check(signature.length == 256 && identity.verify(signature, "AE5-TEST"), "identity signature");
        check(!identity.verify(signature, "OTHER"), "identity rejects other device");
        check(identity.publicKeyBase64().length() > 300, "public key export");
        PxcIdentity restored = PxcIdentity.fromEncoded(identity.phoneId, identity.privateKeyBase64(), identity.publicKeyBase64());
        check(restored.phoneId.equals(identity.phoneId) && restored.verify(signature, "AE5-TEST"), "identity survives restart");
        System.out.println("ProtocolTest: 13 checks passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private interface IoAction { void run() throws Exception; }

    private static void expectIOException(IoAction action, String message) throws Exception {
        try { action.run(); } catch (IOException expected) { return; }
        throw new AssertionError(message);
    }
}
