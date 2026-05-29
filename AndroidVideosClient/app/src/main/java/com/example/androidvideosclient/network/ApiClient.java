package com.example.androidvideosclient.network;

import okhttp3.OkHttpClient;
import okhttp3.logging.HttpLoggingInterceptor;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class ApiClient {

    // 1. Эмулятор AVD
    // public static final String BASE_URL = "http://10.0.2.2:5032/";

    // 2. Реальное устройство по Wi-Fi — замени на свой IP
    // public static final String BASE_URL = "http://192.168.1.5:5032/";

    // 3. ngrok — замени на свой URL
    public static final String BASE_URL = "https://sedate-plank-contrite.ngrok-free.dev/";

    private static ApiService instance;

    public static ApiService get() {
        if (instance == null) {
            HttpLoggingInterceptor logging = new HttpLoggingInterceptor();
            logging.setLevel(HttpLoggingInterceptor.Level.BODY);

            OkHttpClient client = new OkHttpClient.Builder()
                    .addInterceptor(logging)
                    // ngrok: пропускаем предупредительную HTML-страницу для не-браузерных запросов
                    .addInterceptor(chain -> chain.proceed(
                            chain.request().newBuilder()
                                    .addHeader("ngrok-skip-browser-warning", "true")
                                    .build()))
                    .build();

            instance = new Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build()
                    .create(ApiService.class);
        }
        return instance;
    }

    public static void reset() {
        instance = null;
    }
}
