package com.example.androidvideosclient.model;

import com.google.gson.annotations.SerializedName;

public class Comment {
    @SerializedName("id")           private int id;
    @SerializedName("text")         private String text;
    @SerializedName("createdAt")    private String createdAt;
    @SerializedName("userName")     private String userName;
    @SerializedName("userAvatarUrl") private String userAvatarUrl;

    public int getId()           { return id; }
    public String getText()      { return text; }
    public String getCreatedAt() { return createdAt; }
    public String getUserName()  { return userName != null ? userName : ""; }
    public String getUserAvatarUrl() { return userAvatarUrl != null ? userAvatarUrl : ""; }
}
