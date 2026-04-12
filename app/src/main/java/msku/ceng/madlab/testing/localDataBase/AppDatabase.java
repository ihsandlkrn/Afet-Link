package msku.ceng.madlab.testing.localDataBase;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

// CRITICAL IMPORT FOR ENCRYPTION
import net.sqlcipher.database.SupportFactory;

/**
 * The main Room Database class managing local offline storage.
 * SECURED WITH SQLCIPHER AND ANDROID HARDWARE KEYSTORE.
 */
@Database(entities = {AidRequestEntity.class}, version = 1, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    public abstract AidRequestDao aidRequestDao();

    private static volatile AppDatabase INSTANCE;

    // Singleton pattern to prevent multiple instances of database opened at the same time
    public static AppDatabase getDatabase(final Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {

                    // 1. Retrieve the hardware-secured random passphrase
                    byte[] passphrase = msku.ceng.madlab.testing.security.DatabaseSecretHelper.getDatabasePassphrase(context);

                    // 2. Initialize SQLCipher Support Factory with our passphrase
                    SupportFactory factory = new SupportFactory(passphrase);

                    // 3. Build the Room database using the encrypted factory
                    INSTANCE = Room.databaseBuilder(context.getApplicationContext(),
                                    AppDatabase.class, "afetlink_local_db")
                            .openHelperFactory(factory) // CRITICAL: This enables SQLCipher!
                            .fallbackToDestructiveMigration()
                            .build();
                }
            }
        }
        return INSTANCE;
    }
}