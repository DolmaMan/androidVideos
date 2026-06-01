package com.example.androidvideosclient.model;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class UserProfile {
    @SerializedName("name")      private String           name;
    @SerializedName("email")     private String           email;
    @SerializedName("avatarUrl") private String           avatarUrl;
    @SerializedName("authDate")  private String           authDate;
    @SerializedName("favorites") private List<VideoGroup> favorites;

    public String           getName()      { return name != null ? name : ""; }
    public String           getEmail()     { return email != null ? email : ""; }
    public String           getAvatarUrl() { return avatarUrl != null ? avatarUrl : ""; }
    public String           getAuthDate()  { return authDate != null ? authDate : ""; }
    public List<VideoGroup> getFavorites() { return favorites; }
}
