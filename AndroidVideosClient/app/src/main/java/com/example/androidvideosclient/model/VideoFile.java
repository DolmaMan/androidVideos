package com.example.androidvideosclient.model;

import com.google.gson.annotations.SerializedName;

public class VideoFile {
    @SerializedName("id")         private int    id;
    @SerializedName("quality")    private String quality;
    @SerializedName("fileSize")   private long   fileSize;
    /** Duration in ms, populated by the server via TagLib. Reliable for any MP4 layout. */
    @SerializedName("durationMs") private long   durationMs;

    public VideoFile(int id, int groupId, String quality, long fileSize) {
        this.id       = id;
        this.quality  = quality;
        this.fileSize = fileSize;
    }

    public int    getId()         { return id; }
    public String getQuality()    { return quality; }
    public long   getFileSize()   { return fileSize; }
    public long   getDurationMs() { return durationMs; }
}
