package msku.ceng.madlab.testing.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import java.security.KeyStore;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Handles the generation and secure storage of the Room database passphrase.
 * It uses the Android Hardware Keystore to encrypt a randomly generated 256-bit passphrase.
 * This prevents the passphrase from being extracted even if the device is rooted.
 */
public class DatabaseSecretHelper {

    private static final String TAG = "DatabaseSecretHelper";
    private static final String KEYSTORE_ALIAS = "AfetLinkDBKeyAlias";
    private static final String PREF_NAME = "AfetLinkSecurePrefs";
    private static final String PREF_ENCRYPTED_PASSPHRASE = "encrypted_db_passphrase";
    private static final String PREF_IV = "db_passphrase_iv";

    /**
     * Retrieves the raw 32-byte database passphrase.
     * If it doesn't exist, generates a new one, encrypts it via Keystore, and saves it.
     */
    public static byte[] getDatabasePassphrase(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        String encryptedPassphrase64 = prefs.getString(PREF_ENCRYPTED_PASSPHRASE, null);
        String iv64 = prefs.getString(PREF_IV, null);

        if (encryptedPassphrase64 != null && iv64 != null) {
            // Passphrase exists, decrypt and return it
            return decryptPassphraseWithKeystore(
                    Base64.decode(encryptedPassphrase64, Base64.DEFAULT),
                    Base64.decode(iv64, Base64.DEFAULT)
            );
        } else {
            // First app launch: Generate a totally random 256-bit (32 byte) passphrase
            byte[] newPassphrase = new byte[32];
            new SecureRandom().nextBytes(newPassphrase);

            // Encrypt this new passphrase using the Android Hardware Keystore
            encryptAndSavePassphrase(context, newPassphrase);

            Log.d(TAG, "New hardware-backed database passphrase generated and secured.");
            return newPassphrase;
        }
    }

    /**
     * Generates an AES key inside the Hardware Keystore (if not exists)
     * and uses it to encrypt our random database passphrase.
     */
    private static void encryptAndSavePassphrase(Context context, byte[] rawPassphrase) {
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);

            if (!keyStore.containsAlias(KEYSTORE_ALIAS)) {
                KeyGenerator keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
                KeyGenParameterSpec keySpec = new KeyGenParameterSpec.Builder(
                        KEYSTORE_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build();
                keyGenerator.init(keySpec);
                keyGenerator.generateKey();
            }

            SecretKey secretKey = (SecretKey) keyStore.getKey(KEYSTORE_ALIAS, null);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secretKey);

            byte[] iv = cipher.getIV();
            byte[] encryptedPassphrase = cipher.doFinal(rawPassphrase);

            SharedPreferences.Editor editor = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit();
            editor.putString(PREF_ENCRYPTED_PASSPHRASE, Base64.encodeToString(encryptedPassphrase, Base64.DEFAULT));
            editor.putString(PREF_IV, Base64.encodeToString(iv, Base64.DEFAULT));
            editor.apply();

        } catch (Exception e) {
            Log.e(TAG, "Error securing database passphrase: " + e.getMessage());
        }
    }

    /**
     * Decrypts the stored passphrase using the hardware-bound AES key.
     */
    private static byte[] decryptPassphraseWithKeystore(byte[] encryptedPassphrase, byte[] iv) {
        try {
            KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
            keyStore.load(null);
            SecretKey secretKey = (SecretKey) keyStore.getKey(KEYSTORE_ALIAS, null);

            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            GCMParameterSpec spec = new GCMParameterSpec(128, iv);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec);

            return cipher.doFinal(encryptedPassphrase);
        } catch (Exception e) {
            Log.e(TAG, "Error decrypting database passphrase! Data might be lost. " + e.getMessage());
            return new byte[0];
        }
    }
}