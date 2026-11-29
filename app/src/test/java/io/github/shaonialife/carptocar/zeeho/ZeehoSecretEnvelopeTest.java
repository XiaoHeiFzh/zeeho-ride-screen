package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;

import java.security.SecureRandom;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.Assert.*;

public class ZeehoSecretEnvelopeTest {
    @Test public void encryptionLetsProviderGenerateIv() throws Exception {
        byte[] bytes = new byte[32];
        SecretKeySpec key = new SecretKeySpec(bytes, "AES");
        SecureRandom forbiddenCallerIv = new SecureRandom() {
            @Override public void nextBytes(byte[] target) {
                throw new AssertionError("envelope must not generate a caller-provided IV");
            }
        };
        String first = ZeehoSecretEnvelope.seal(key, "identity_private", "private-key", forbiddenCallerIv);
        String second = ZeehoSecretEnvelope.seal(key, "identity_private", "private-key", forbiddenCallerIv);
        assertNotEquals(first, second);
        assertEquals("private-key", ZeehoSecretEnvelope.open(key, "identity_private", first));
        assertEquals("private-key", ZeehoSecretEnvelope.open(key, "identity_private", second));
    }
}
