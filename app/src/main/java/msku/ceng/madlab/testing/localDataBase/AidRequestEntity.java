package msku.ceng.madlab.testing.localDataBase;


import androidx.room.Entity;
import androidx.room.PrimaryKey;

import androidx.annotation.NonNull;


/**
 * Represents the SQLite table for storing offline aid requests.
 */
@Entity(tableName = "aid_requests")
public class AidRequestEntity {

    @PrimaryKey
    @NonNull
    public String requestId ="";

    public  String userId;

    public Long timeStamp;

    public String description;

    public String urgency;

    public String location;

    public  String address;
    // We store the list of packages as a JSON string to keep database structure simple
    public String requestedPackagesJson;



}
