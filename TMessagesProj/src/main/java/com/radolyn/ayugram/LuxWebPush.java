package com.radolyn.ayugram;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Keys of one Web Push subscription and the decryption of what comes for it.
 * "aes128gcm" is RFC 8291, "aesgcm" is draft-ietf-webpush-encryption-04. Nothing of Android is used here,
 * so the examples from both documents are run on a computer.
 */
public final class LuxWebPush {

    private static final int POINT = 65, SALT = 16, TAG = 16;
    /** What stands before the 65 bytes of a P-256 point in an encoded public key. */
    private static final byte[] POINT_HEADER = {
            0x30, 0x59, 0x30, 0x13, 0x06, 0x07, 0x2a, (byte) 0x86, 0x48, (byte) 0xce, 0x3d, 0x02, 0x01,
            0x06, 0x08, 0x2a, (byte) 0x86, 0x48, (byte) 0xce, 0x3d, 0x03, 0x01, 0x07, 0x03, 0x42, 0x00
    };

    /** Encoded with PKCS#8. */
    public final byte[] privateKey;
    public final byte[] publicPoint;
    public final byte[] auth;

    public LuxWebPush(byte[] privateKey, byte[] publicPoint, byte[] auth) {
        this.privateKey = privateKey;
        this.publicPoint = publicPoint;
        this.auth = auth;
    }

    public static LuxWebPush generate() throws GeneralSecurityException {
        final KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        final KeyPair pair = generator.generateKeyPair();
        final byte[] auth = new byte[16];
        new SecureRandom().nextBytes(auth);
        return new LuxWebPush(pair.getPrivate().getEncoded(), point((ECPublicKey) pair.getPublic()), auth);
    }

    /**
     * @param encoding   the header "content-encoding", may be missing for the old way
     * @param encryption the header "encryption" with the salt, only for the old way
     * @param cryptoKey  the header "crypto-key" with the key of the sender, only for the old way
     */
    public byte[] decrypt(byte[] body, String encoding, String encryption, String cryptoKey) throws GeneralSecurityException {
        return "aes128gcm".equals(encoding)
                ? decryptNew(body)
                : decryptOld(body, decode(field(encryption, "salt")), decode(field(cryptoKey, "dh")));
    }

    private byte[] decryptNew(byte[] body) throws GeneralSecurityException {
        final int start = SALT + 4 + 1 + POINT;
        if (body.length < start + TAG + 1 || body[SALT + 4] != POINT) {
            throw new GeneralSecurityException("not a message of aes128gcm");
        }
        final byte[] salt = Arrays.copyOf(body, SALT), sender = Arrays.copyOfRange(body, SALT + 5, start);
        final byte[] key = hmac(hmac(auth, secret(sender)), bytes("WebPush: info\0"), publicPoint, sender, ONE);
        final byte[] random = hmac(salt, key);
        final byte[] plain = open(body, start, hmac(random, bytes("Content-Encoding: aes128gcm\0"), ONE),
                hmac(random, bytes("Content-Encoding: nonce\0"), ONE));
        int end = plain.length - 1; // the text, 0x02, zeroes
        while (end >= 0 && plain[end] == 0) end--;
        if (end < 0 || plain[end] != 2) {
            throw new GeneralSecurityException("wrong padding");
        }
        return Arrays.copyOf(plain, end);
    }

    private byte[] decryptOld(byte[] body, byte[] salt, byte[] sender) throws GeneralSecurityException {
        if (salt.length != SALT || sender.length != POINT || body.length < TAG + 2) {
            throw new GeneralSecurityException("not a message of aesgcm");
        }
        final byte[] key = hmac(hmac(auth, secret(sender)), bytes("Content-Encoding: auth\0"), ONE);
        final byte[] random = hmac(salt, key);
        final byte[] size = {0, POINT};
        final byte[] plain = open(body, 0,
                hmac(random, bytes("Content-Encoding: aesgcm\0P-256\0"), size, publicPoint, size, sender, ONE),
                hmac(random, bytes("Content-Encoding: nonce\0P-256\0"), size, publicPoint, size, sender, ONE));
        final int start = 2 + ((plain[0] & 0xff) << 8 | plain[1] & 0xff); // the length of the padding, the padding, the text
        if (start > plain.length) {
            throw new GeneralSecurityException("wrong padding");
        }
        return Arrays.copyOfRange(plain, start, plain.length);
    }

    private static byte[] open(byte[] body, int start, byte[] key, byte[] nonce) throws GeneralSecurityException {
        final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, 0, 16, "AES"), new GCMParameterSpec(TAG * 8, nonce, 0, 12));
        return cipher.doFinal(body, start, body.length - start);
    }

    private byte[] secret(byte[] sender) throws GeneralSecurityException {
        final KeyFactory factory = KeyFactory.getInstance("EC");
        final PrivateKey mine = factory.generatePrivate(new PKCS8EncodedKeySpec(privateKey));
        final byte[] encoded = Arrays.copyOf(POINT_HEADER, POINT_HEADER.length + POINT);
        System.arraycopy(sender, 0, encoded, POINT_HEADER.length, POINT);
        final PublicKey other = factory.generatePublic(new X509EncodedKeySpec(encoded));
        final KeyAgreement agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(mine);
        agreement.doPhase(other, true);
        return agreement.generateSecret();
    }

    private static final byte[] ONE = {1};

    private static byte[] hmac(byte[] key, byte[]... parts) throws GeneralSecurityException {
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        for (byte[] part : parts) mac.update(part);
        return mac.doFinal();
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] point(ECPublicKey key) {
        final byte[] result = new byte[POINT];
        result[0] = 4;
        number(key.getW().getAffineX(), result, 1);
        number(key.getW().getAffineY(), result, 33);
        return result;
    }

    private static void number(BigInteger value, byte[] to, int offset) {
        final byte[] bytes = value.toByteArray(); // may be shorter than 32 bytes or have a zero in front
        final int length = Math.min(32, bytes.length);
        System.arraycopy(bytes, bytes.length - length, to, offset + 32 - length, length);
    }

    /** The value of one field in a header such as {@code keyid=p256dh;dh="BNoR...",p256ecdsa=BDd3...}. */
    static String field(String header, String name) {
        if (header != null) {
            for (String part : header.split("[;,]")) {
                part = part.trim();
                if (part.startsWith(name + "=")) {
                    return part.substring(name.length() + 1).replace("\"", "");
                }
            }
        }
        return "";
    }

    private static final String LETTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

    /** Base64 for addresses, without the signs at the end. */
    public static String encode(byte[] data) {
        final StringBuilder result = new StringBuilder();
        for (int i = 0; i < data.length; i += 3) {
            final int left = Math.min(3, data.length - i);
            int bits = 0;
            for (int b = 0; b < 3; b++) bits = bits << 8 | (b < left ? data[i + b] & 0xff : 0);
            for (int c = 0; c <= left; c++) result.append(LETTERS.charAt(bits >> 18 - 6 * c & 63));
        }
        return result.toString();
    }

    /** Takes both alphabets of Base64 and does not care about the signs at the end. */
    public static byte[] decode(String text) {
        final ByteArrayOutputStream result = new ByteArrayOutputStream();
        int bits = 0, count = 0;
        for (int i = 0; i < text.length(); i++) {
            final char letter = text.charAt(i);
            final int value = LETTERS.indexOf(letter == '+' ? '-' : letter == '/' ? '_' : letter);
            if (value < 0) continue;
            bits = bits << 6 | value;
            count += 6;
            if (count >= 8) {
                count -= 8;
                result.write(bits >> count & 0xff);
            }
        }
        return result.toByteArray();
    }
}
