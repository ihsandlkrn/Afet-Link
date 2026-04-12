package msku.ceng.madlab.testing.model;

import java.util.List;
import java.io.Serializable;

//It stores location, urgency, requested packages (food, heating), and address information.
public class AidRequest implements Serializable {

    private String requestId; // Unique identifier for the request
    private String userId; // User ID associated with the request
    private long timestamp; // Timestamp when the request was created
    private String description; // Description of the request
    private String urgency;  // Urgency level of the request
    private String location; // Location information
    private List<String> requestedPackages; // List of requested packages (e.g., food, heating)
    private String address; // Address information

    public AidRequest(){} // empty constructor.(for GSON and PostgeSql)

    // Constructor
    public AidRequest(String requestId,String userId, String description, String urgency, String location, List<String> requestedPackages, String address,long timestamp) {
        this.requestId = requestId;
        this.userId = userId;
        this.description = description;
        this.urgency = urgency;
        this.location = location;
        this.requestedPackages = requestedPackages;
        this.address = address;
        this.timestamp = timestamp;

    }

    public String getRequestId(){
        return requestId;
    }
    public void setRequestId(String requestId){
        this.requestId = requestId;
    }
    public String getUserId(){
        return userId;
    }
    public void setUserId (String userId){
        this.userId = userId;
    }
    public long getTimestamp(){
        return timestamp;
    }
    public void setTimestamp(long timestamp){
        this.timestamp = timestamp;
    }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getUrgency() { return urgency; }
    public void setUrgency(String urgency){
        this.urgency = urgency;
    }
    public String getLocation() { return location; }
    public void setLocation(String location) { this.location = location; }
    public List<String> getRequestedPackages() { return requestedPackages; }
    public void setRequestedPackages(List<String> requestedPackages) { this.requestedPackages = requestedPackages; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
}