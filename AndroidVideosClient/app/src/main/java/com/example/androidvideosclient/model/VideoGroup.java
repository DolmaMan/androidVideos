package com.example.androidvideosclient.model;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class VideoGroup {
    @SerializedName("id")           private int id;
    @SerializedName("title")        private String title;
    @SerializedName("addedDate")    private String addedDate;   // ISO-8601 string
    @SerializedName("files")        private List<VideoFile> files;
    @SerializedName("isFavorite")   private boolean isFavorite;
    @SerializedName("commentCount") private int commentCount;

    public VideoGroup(int id, String title, long addedMs, List<VideoFile> files,
                      boolean isFavorite, int commentCount) {
        this.id = id;
        this.title = title;
        this.addedDate = String.valueOf(addedMs);
        this.files = files;
        this.isFavorite = isFavorite;
        this.commentCount = commentCount;
    }

    public int getId()              { return id; }
    public String getTitle()        { return title; }
    public String getAddedDate()    { return addedDate; }
    public List<VideoFile> getFiles() { return files; }
    public boolean isFavorite()     { return isFavorite; }
    public int getCommentCount()    { return commentCount; }
    public void setFavorite(boolean f) { this.isFavorite = f; }
}
