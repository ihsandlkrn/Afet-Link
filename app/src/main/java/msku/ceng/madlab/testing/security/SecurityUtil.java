package msku.ceng.madlab.testing.security;

import android.util.Base64;
import android.util.Log;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * Utility class for AES-128 Encryption & Decryption.
 * Secures JSON payloads before broadcasting them over the Mesh Network.
 */
public class SecurityUtil {

    private static final String TAG = "SecurityUtil";

    // 16-character (128-bit) Secret Key.
    // In a real production environment, this should be hidden in C++ code using NDK or Keystore.
    private static final String SECRET_KEY = "AfetLinkMesh2026";

    /**
     * Encrypts plain text (JSON) into an unreadable Base64 AES string.
     */
    public static String encrypt(String plainText) {
        try {
            SecretKeySpec secretKey = new SecretKeySpec(SECRET_KEY.getBytes("UTF-8"), "AES");
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey);

            byte[] encryptedBytes = cipher.doFinal(plainText.getBytes("UTF-8"));
            return Base64.encodeToString(encryptedBytes, Base64.DEFAULT); // Convert bytes to safe string
        } catch (Exception e) {
            Log.e(TAG, "Encryption failed: " + e.getMessage());
            return null;
        }
    }

    /**
     * Decrypts the Base64 AES string back into readable plain text (JSON).
     */
    public static String decrypt(String encryptedText) {
        try {
            SecretKeySpec secretKey = new SecretKeySpec(SECRET_KEY.getBytes("UTF-8"), "AES");
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, secretKey);

            byte[] decryptedBytes = cipher.doFinal(Base64.decode(encryptedText, Base64.DEFAULT));
            return new String(decryptedBytes, "UTF-8");
        } catch (Exception e) {
            Log.e(TAG, "Decryption failed (Possible wrong key or corrupted data): " + e.getMessage());
            return null;
        }
    }
}