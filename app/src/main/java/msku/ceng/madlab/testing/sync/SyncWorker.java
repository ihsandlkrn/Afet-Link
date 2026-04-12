package msku.ceng.madlab.testing.sync;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.util.List;
import java.lang.reflect.Type;

import msku.ceng.madlab.testing.localDataBase.AppDatabase;
import msku.ceng.madlab.testing.localDataBase.AidRequestEntity;
import msku.ceng.madlab.testing.model.AidRequest;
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
        List<AidRequestEntity> pendingRequests = db.aidRequestDao().getAllRequests();

        if (pendingRequests == null || pendingRequests.isEmpty()) {
            Log.d(TAG, "No pending requests found in local storage. Sync finished.");
            return Result.success();
        }

        Gson gson = new Gson();
        Type stringListType = new TypeToken<List<String>>(){}.getType();

        boolean hasErrors = false;

        for (AidRequestEntity entity : pendingRequests) {
            try {
                // Convert Room Entity back to our network Model (AidRequest)
                AidRequest payload = new AidRequest();
                payload.setRequestId(entity.requestId);
                payload.setUserId(entity.userId);
                payload.setTimestamp(entity.timeStamp);
                payload.setDescription(entity.description);
                payload.setUrgency(entity.urgency);
                payload.setLocation(entity.location);
                payload.setAddress(entity.address);

                // Convert JSON string back to List<String>
                List<String> packages = gson.fromJson(entity.requestedPackagesJson, stringListType);
                payload.setRequestedPackages(packages);

                // Send to Spring Boot Server synchronously (since Worker runs on a background thread)
                Response<Void> response = ApiClient.getApiService().submitAidRequest(payload).execute();

                if (response.isSuccessful()) {
                    Log.d(TAG, "Successfully synced request: " + entity.requestId);
                    // Critical: Delete the request from local DB to prevent resending
                    db.aidRequestDao().deleteRequest(entity);
                } else {
                    Log.e(TAG, "Server rejected request " + entity.requestId + " with code: " + response.code());
                    hasErrors = true; // Keep it in DB and try again later
                }

            } catch (Exception e) {
                Log.e(TAG, "Network or processing error during sync: " + e.getMessage());
                hasErrors = true;
            }
        }

        // If some requests failed (e.g., server down), tell WorkManager to retry later
        if (hasErrors) {
            return Result.retry();
        }

        Log.d(TAG, "All offline data successfully synchronized and cleared from local DB.");
        return Result.success();
    }
}