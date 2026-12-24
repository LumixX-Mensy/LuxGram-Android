/*
 * LuxGram. Licensed under GNU GPL v. 2 or later.
 */
package com.radolyn.ayugram;

import android.util.Base64;

import org.json.JSONObject;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.text.Normalizer;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** What is made out of a password. The password itself is never written anywhere. The same as in LuxGram for the iPhone. */
final class LuxSecret {

    static final int ROUNDS = 200_000;
    private static final int SALT = 16, NONCE = 12, TAG = 128;

    private LuxSecret() {}

    static byte[] salt() {
        final byte[] salt = new byte[SALT];
        new SecureRandom().nextBytes(salt);
        return salt;
    }

    /** PBKDF2 with SHA-256: 32 bytes. Slow on purpose, so that guessing is slow too. Not for the main thread. */
    static byte[] derive(String password, byte[] salt, int rounds) throws GeneralSecurityException {
        final String text = Normalizer.normalize(password, Normalizer.Form.NFC);
        if (text.isEmpty() || salt.length == 0 || rounds <= 0) {
            throw new GeneralSecurityException("nothing to derive from");
        }
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(text.toCharArray(), salt, rounds, 256)).getEncoded();
        } catch (GeneralSecurityException old) { // before Android 8 there is only the one with SHA-1
            final Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(text.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(salt);
            byte[] block = mac.doFinal(new byte[]{0, 0, 0, 1});
            final byte[] result = block.clone();
            for (int i = 1; i < rounds; i++) {
                block = mac.doFinal(block);
                for (int k = 0; k < result.length; k++) result[k] ^= block[k];
            }
            return result;
        }
    }

    static String text(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.NO_WRAP);
    }

    static byte[] bytes(String text) {
        return Base64.decode(text, Base64.DEFAULT);
    }

    static JSONObject seal(byte[] data, String password) throws Exception {
        final byte[] salt = salt(), nonce = new byte[NONCE];
        new SecureRandom().nextBytes(nonce);
        final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(derive(password, salt, ROUNDS), "AES"), new GCMParameterSpec(TAG, nonce));
        final byte[] box = cipher.doFinal(data);
        final JSONObject sealed = new JSONObject();
        sealed.put("salt", text(salt));
        sealed.put("rounds", ROUNDS);
        sealed.put("box", text(ByteBuffer.allocate(NONCE + box.length).put(nonce).put(box).array()));
        return sealed;
    }

    /** @return null for a wrong password and for a damaged file */
    static byte[] open(JSONObject sealed, String password) {
        try {
            final int rounds = sealed.getInt("rounds");
            if (rounds < 1_000 || rounds > 5_000_000) return null; // a file from somebody else could ask for so many that the app would stand still
            final byte[] box = bytes(sealed.getString("box"));
            final Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(derive(password, bytes(sealed.getString("salt")), rounds), "AES"), new GCMParameterSpec(TAG, box, 0, NONCE));
            return cipher.doFinal(box, NONCE, box.length - NONCE);
        } catch (Exception e) {
            return null;
        }
    }

    /** Takes the same time wherever the difference is. */
    static boolean same(byte[] a, byte[] b) {
        return MessageDigest.isEqual(a, b);
    }
}
