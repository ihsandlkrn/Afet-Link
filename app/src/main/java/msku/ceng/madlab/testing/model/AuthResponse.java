package msku.ceng.madlab.testing.model;

import com.google.gson.annotations.SerializedName;

public class AuthResponse {

    @SerializedName("userId")
    private Long userId;
    @SerializedName("name")
    private String name;
    @SerializedName("role")
    private String role;
    @SerializedName("message")
    private  String message;

    public Long getUserId() { return userId; }
    public String getName() { return name; }
    public String getRole() { return role; }
    public String getMessage() { return message; }

}
