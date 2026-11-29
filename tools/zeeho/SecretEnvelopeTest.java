import io.github.shaonialife.carptocar.zeeho.ZeehoSecretEnvelope;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

public final class SecretEnvelopeTest {
    public static void main(String[] args) throws Exception {
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(256);
        SecretKey key = generator.generateKey();
        String sealed = ZeehoSecretEnvelope.seal(key, "wifi", "private-passphrase", new SecureRandom());
        check(!sealed.contains("private-passphrase"), "ciphertext does not contain plaintext");
        check("private-passphrase".equals(ZeehoSecretEnvelope.open(key, "wifi", sealed)), "round trip");
        boolean rejected = false;
        try { ZeehoSecretEnvelope.open(key, "identity", sealed); }
        catch (GeneralSecurityException expected) { rejected = true; }
        check(rejected, "purpose binding rejects swapped secret");
        char[] mutated = sealed.toCharArray();
        mutated[mutated.length - 3] = mutated[mutated.length - 3] == 'A' ? 'B' : 'A';
        rejected = false;
        try { ZeehoSecretEnvelope.open(key, "wifi", new String(mutated)); }
        catch (GeneralSecurityException expected) { rejected = true; }
        check(rejected, "tampered ciphertext rejected");
        System.out.println("SecretEnvelopeTest: 4 checks passed");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
