package msku.ceng.madlab.testing.security;

import android.util.Base64;
import android.util.Log;

import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/**
 * Utility class for AES-128 Encryption & Decryption.
 * Uses NDK (C++) to securely load the secret key.
 */
public class SecurityUtil {

    private static final String TAG = "SecurityUtil";

    // 1. Load the C++ library (native-lib.so) into memory.
    static {
        System.loadLibrary("native-lib");
    }

    // 2. Create a hyperlink to the method in C++ (We removed the hardcoded password!)
    public static native String getMeshSecretKey();


    /**
     * Encrypts plain text (JSON) into an unreadable Base64 AES string.
     */
    public static String encrypt(String plainText) {
        try {
            // Retrieve the password from the secure C++ layer at runtime
            String secureKey = getMeshSecretKey();

            SecretKeySpec secretKeySpec = new SecretKeySpec(secureKey.getBytes("UTF-8"), "AES");
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKeySpec);

            byte[] encryptedBytes = cipher.doFinal(plainText.getBytes("UTF-8"));
            return Base64.encodeToString(encryptedBytes, Base64.NO_WRAP);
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
            // Retrieve the password from the secure C++ layer at runtime
            String secureKey = getMeshSecretKey();

            SecretKeySpec secretKeySpec = new SecretKeySpec(secureKey.getBytes("UTF-8"), "AES");
            Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
            cipher.init(Cipher.DECRYPT_MODE, secretKeySpec);

            byte[] decryptedBytes = cipher.doFinal(Base64.decode(encryptedText, Base64.DEFAULT));
            return new String(decryptedBytes, "UTF-8");
        } catch (Exception e) {
            Log.e(TAG, "Decryption failed (Possible wrong key or corrupted data): " + e.getMessage());
            return null;
        }
    }
}