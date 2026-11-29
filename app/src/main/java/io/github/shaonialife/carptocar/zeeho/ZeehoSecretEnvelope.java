package io.github.shaonialife.carptocar.zeeho;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Versioned AES-GCM envelope; purpose is authenticated as associated data. */
public final class ZeehoSecretEnvelope {
    private ZeehoSecretEnvelope() {}

    public static String seal(SecretKey key, String purpose, String plain, SecureRandom random)
            throws GeneralSecurityException {
        if (plain == null || purpose == null || purpose.isEmpty()) throw new GeneralSecurityException("missing secret");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        // Android Keystore rejects caller-provided IVs for randomized keys, even if they came
        // from SecureRandom. Keep the parameter for callers, but let the provider create the IV.
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = cipher.getIV();
        if (iv == null || iv.length != 12) throw new GeneralSecurityException("invalid provider GCM IV");
        cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
        byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] envelope = new byte[1 + iv.length + encrypted.length];
        envelope[0] = 1;
        System.arraycopy(iv, 0, envelope, 1, iv.length);
        System.arraycopy(encrypted, 0, envelope, 1 + iv.length, encrypted.length);
        return Base64.getEncoder().encodeToString(envelope);
    }

    public static String open(SecretKey key, String purpose, String sealed) throws GeneralSecurityException {
        byte[] envelope;
        try { envelope = Base64.getDecoder().decode(sealed); }
        catch (IllegalArgumentException | NullPointerException error) {
            throw new GeneralSecurityException("invalid secret encoding", error);
        }
        if (envelope.length < 30 || envelope[0] != 1 || purpose == null || purpose.isEmpty()) {
            throw new GeneralSecurityException("invalid secret envelope");
        }
        byte[] iv = new byte[12];
        System.arraycopy(envelope, 1, iv, 0, iv.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
        cipher.updateAAD(purpose.getBytes(StandardCharsets.UTF_8));
        return new String(cipher.doFinal(envelope, 13, envelope.length - 13), StandardCharsets.UTF_8);
    }
}
