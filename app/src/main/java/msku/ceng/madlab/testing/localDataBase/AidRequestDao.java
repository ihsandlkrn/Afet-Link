package msku.ceng.madlab.testing.localDataBase;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

/**
 * Data Access Object (DAO) for executing database operations.
 */
@Dao
public interface AidRequestDao {

    // If a request with the same ID arrives, ignore it (prevents duplication in Mesh network)
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    void insertRequest(AidRequestEntity request);

    // Fetch all stored requests, ordered by the newest first
    @Query("SELECT * FROM aid_requests ORDER BY timestamp DESC")
    List<AidRequestEntity> getAllRequests();

    // Check if a specific request already exists in the local database
    @Query("SELECT EXISTS(SELECT 1 FROM aid_requests WHERE requestId = :id)")
    boolean doesRequestExist(String id);

    // Remove a request (e.g., when it is successfully uploaded to the online server)
    @Delete
    void deleteRequest(AidRequestEntity request);
}