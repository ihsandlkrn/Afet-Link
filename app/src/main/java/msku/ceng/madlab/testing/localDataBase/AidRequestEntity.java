package msku.ceng.madlab.testing.localDataBase;

import androidx.room.Entity;
import androidx.room.PrimaryKey;
import androidx.annotation.NonNull;

/**
 * THE ENVELOPE (Zarfın Dışı - Zırhlı Taşıyıcı)
 * Represents the SQLite table for storing offline aid requests.
 * Intermediate mesh nodes only see this metadata. They NEVER see the user's location or details.
 */
@Entity(tableName = "aid_requests")
public class AidRequestEntity {

    // METADATA 1: For Deduplication (Yankı Önleme)
    @PrimaryKey
    @NonNull
    public String requestId = "";

    // METADATA 2: For packet expiration and sorting (Zaman Aşımı Kontrolü)
    public long timestamp;

    // THE SECRET PAYLOAD (Zarfın İçi)
    // Contains the AES-128 encrypted JSON string of the actual user data.
    // Only the Central Server (Backend) has the key to decrypt this string.
    public String encryptedPayload;

}