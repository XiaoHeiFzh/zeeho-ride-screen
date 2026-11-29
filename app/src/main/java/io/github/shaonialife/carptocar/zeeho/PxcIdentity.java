package io.github.shaonialife.carptocar.zeeho;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;

/** Fresh app-owned RSA identity; PXC signs raw HUID with PKCS#1 v1.5 type 1 padding. */
public final class PxcIdentity {
    public final String phoneId;
    private final RSAPrivateKey privateKey;
    private final RSAPublicKey publicKey;

    private PxcIdentity(String phoneId, KeyPair pair) {
        this.phoneId = phoneId;
        this.privateKey = (RSAPrivateKey) pair.getPrivate();
        this.publicKey = (RSAPublicKey) pair.getPublic();
    }

    public static PxcIdentity generate() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return new PxcIdentity(UUID.randomUUID().toString(), generator.generateKeyPair());
    }

    public String publicKeyBase64() {
        return Base64.getEncoder().encodeToString(publicKey.getEncoded());
    }

    public String privateKeyBase64() {
        return Base64.getEncoder().encodeToString(privateKey.getEncoded());
    }

    public static PxcIdentity fromEncoded(String phoneId, String privatePkcs8, String publicX509) throws Exception {
        UUID.fromString(phoneId);
        KeyFactory factory = KeyFactory.getInstance("RSA");
        KeyPair pair = new KeyPair(
                factory.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicX509))),
                factory.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(privatePkcs8))));
        PxcIdentity identity = new PxcIdentity(phoneId, pair);
        if (!identity.verify(identity.sign("identity-check"), "identity-check")) throw new IOException("identity key mismatch");
        return identity;
    }

    public byte[] sign(String huid) throws IOException {
        byte[] message = huid.getBytes(StandardCharsets.UTF_8);
        int blockSize = (privateKey.getModulus().bitLength() + 7) / 8;
        if (message.length == 0 || message.length > blockSize - 11) throw new IOException("invalid HUID length");
        byte[] padded = new byte[blockSize];
        padded[1] = 1;
        Arrays.fill(padded, 2, blockSize - message.length - 1, (byte) 0xff);
        System.arraycopy(message, 0, padded, blockSize - message.length, message.length);
        BigInteger encoded = new BigInteger(1, padded).modPow(privateKey.getPrivateExponent(), privateKey.getModulus());
        return fixedWidth(encoded, blockSize);
    }

    public boolean verify(byte[] signature, String huid) {
        int blockSize = (publicKey.getModulus().bitLength() + 7) / 8;
        if (signature == null || signature.length != blockSize) return false;
        try {
            byte[] decoded = fixedWidth(new BigInteger(1, signature).modPow(publicKey.getPublicExponent(), publicKey.getModulus()), blockSize);
            byte[] raw = huid.getBytes(StandardCharsets.UTF_8);
            int delimiter = blockSize - raw.length - 1;
            if (decoded[0] != 0 || decoded[1] != 1 || delimiter < 10 || decoded[delimiter] != 0) return false;
            for (int i = 2; i < delimiter; i++) if (decoded[i] != (byte) 0xff) return false;
            for (int i = 0; i < raw.length; i++) if (decoded[delimiter + 1 + i] != raw[i]) return false;
            return true;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static byte[] fixedWidth(BigInteger value, int size) throws IOException {
        byte[] raw = value.toByteArray();
        if (raw.length > size + 1) throw new IOException("RSA block too large");
        byte[] result = new byte[size];
        int copy = Math.min(size, raw.length);
        System.arraycopy(raw, raw.length - copy, result, size - copy, copy);
        return result;
    }
}
