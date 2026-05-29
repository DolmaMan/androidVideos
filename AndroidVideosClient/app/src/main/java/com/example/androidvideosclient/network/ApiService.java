package com.example.androidvideosclient.network;

import com.example.androidvideosclient.model.Comment;
import com.example.androidvideosclient.model.VideoGroup;
import java.util.List;
import java.util.Map;
import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.GET;
import retrofit2.http.Header;
import retrofit2.http.POST;
import retrofit2.http.Path;
import retrofit2.http.Query;

public interface ApiService {

    @GET("api/videos")
    Call<List<VideoGroup>> getVideos(@Query("q") String query);

    @GET("api/videos/{videoGroupId}/comments")
    Call<List<Comment>> getComments(@Path("videoGroupId") int videoGroupId);

    @POST("api/videos/{videoGroupId}/comments")
    Call<Comment> addComment(
            @Header("Authorization") String bearerToken,
            @Path("videoGroupId") int videoGroupId,
            @Body Map<String, String> body);

    @POST("api/favorites/{videoGroupId}")
    Call<Void> addFavorite(
            @Header("Authorization") String bearerToken,
            @Path("videoGroupId") int videoGroupId);

    @retrofit2.http.DELETE("api/favorites/{videoGroupId}")
    Call<Void> removeFavorite(
            @Header("Authorization") String bearerToken,
            @Path("videoGroupId") int videoGroupId);
}
