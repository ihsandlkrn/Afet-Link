package msku.ceng.madlab.testing.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.List;

import msku.ceng.madlab.testing.localDataBase.AppDatabase;
import msku.ceng.madlab.testing.localDataBase.AidRequestEntity;
import msku.ceng.madlab.testing.network.ApiClient;
import retrofit2.Response;

/**
 * A background worker responsible for syncing offline Room DB records to the Cloud.
 * It strictly runs when an active internet connection is detected.
 */
public class SyncWorker extends Worker {

    private static final String TAG = "SYNC_WORKER";

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        Log.d(TAG, "Internet detected! SyncWorker is starting...");

        AppDatabase db = AppDatabase.getDatabase(getApplicationContext());
        List<AidRequestEntity> pendingEnvelopes = db.aidRequestDao().getAllRequests();

        if (pendingEnvelopes == null || pendingEnvelopes.isEmpty()) {
            Log.d(TAG, "No pending envelopes found in local storage. Sync finished.");
            return Result.success();
        }

        boolean hasErrors = false;

        for (AidRequestEntity envelope : pendingEnvelopes) {
            try {
                // YENİ MİMARİ: İçini açmaya çalışmadan DOĞRUDAN ZARFI sunucuya fırlatıyoruz!
                // Backend (Spring Boot) tarafındaki AidController bunu "AidRequestEnvelope" olarak karşılayacak ve şifreyi kendi çözecek.
                Response<Void> response = ApiClient.getApiService().submitAidRequest(envelope).execute();

                if (response.isSuccessful()) {
                    Log.d(TAG, "Successfully synced envelope: " + envelope.requestId);
                    // Sunucuya başarıyla ulaştıysa, kendi telefonumuzdan bu zarfı kalıcı olarak siliyoruz
                    db.aidRequestDao().deleteRequest(envelope);
                } else {
                    Log.e(TAG, "Server rejected envelope " + envelope.requestId + " with code: " + response.code());
                    hasErrors = true; // Hata olduysa DB'de bırak, bir dahaki internet bağlantısında tekrar dener
                }

            } catch (Exception e) {
                Log.e(TAG, "Network or processing error during sync: " + e.getMessage());
                hasErrors = true;
            }
        }

        // Eğer bazı zarflar gönderilemediyse WorkManager'a "daha sonra tekrar dene" diyoruz
        if (hasErrors) {
            return Result.retry();
        }

        Log.d(TAG, "All offline envelopes successfully synchronized and cleared from local DB.");
        return Result.success();
    }
}