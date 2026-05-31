package com.example.buspos.api;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class ApiClient {
    private static Retrofit retrofit = null;
    private static String currentBaseUrl = null;
    private static String currentToken = null;
    private static ApiService apiService = null;

    public static synchronized ApiService getApiService(String baseUrl) {
        return getApiService(baseUrl, "");
    }

    public static synchronized ApiService getApiService(String baseUrl, String token) {
        String normalized = normalizeBaseUrl(baseUrl);
        if (normalized.isEmpty()) normalized = "https://your-backend-domain.onrender.com/";
        String safeToken = token == null ? "" : token.trim();

        if (apiService == null || !normalized.equals(currentBaseUrl) || !safeToken.equals(currentToken)) {
            currentBaseUrl = normalized;
            currentToken = safeToken;
            OkHttpClient client = new OkHttpClient.Builder()
                    .connectTimeout(20, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .retryOnConnectionFailure(true)
                    .addInterceptor(chain -> {
                        Request original = chain.request();
                        Request.Builder builder = original.newBuilder();
                        if (!currentToken.isEmpty()) {
                            builder.header("Authorization", "Bearer " + currentToken);
                        }
                        return chain.proceed(builder.build());
                    })
                    .build();
            retrofit = new Retrofit.Builder()
                    .baseUrl(normalized)
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
            apiService = retrofit.create(ApiService.class);
        }
        return apiService;
    }

    public static String normalizeBaseUrl(String baseUrl) {
        if (baseUrl == null || baseUrl.trim().isEmpty()) return "";
        String cleaned = baseUrl.trim();
        if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) cleaned = "https://" + cleaned;
        if (!cleaned.endsWith("/")) cleaned = cleaned + "/";
        return cleaned;
    }
}
