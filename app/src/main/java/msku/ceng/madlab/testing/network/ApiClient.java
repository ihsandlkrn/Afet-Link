package msku.ceng.madlab.testing.network;

import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

/**
 * Network Client Class.
 * This class uses the Singleton Pattern to provide a shared Retrofit instance
 * for the entire application. It handles the base URL and JSON conversion.
 */
public class ApiClient {

    private static final String BASE_URL = "https://manneristic-subconformably-mikki.ngrok-free.dev/";

    private static Retrofit retrofit = null;

    public static ApiService getApiService() {
        if (retrofit == null) {
            retrofit = new Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();
        }
        return retrofit.create(ApiService.class);
    }
}