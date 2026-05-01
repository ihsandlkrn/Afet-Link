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

public class SyncWorker extends Worker {

    private static final String TAG = "SYNC_WORKER";

    public SyncWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        Log.d(TAG, "Internet connection detected! SyncWorker is initiating Batch Upload...");

        AppDatabase db = AppDatabase.getDatabase(getApplicationContext());

        // 1. Take a snapshot of the current database state
        List<AidRequestEntity> pendingEnvelopes = db.aidRequestDao().getAllRequests();

        if (pendingEnvelopes == null || pendingEnvelopes.isEmpty()) {
            Log.d(TAG, "No locked envelopes to send. Sync finished.");
            return Result.success();
        }

        try {
            // 2.Send the entire list to the API with a single HTTP request
            Response<Void> response = ApiClient.getApiService().submitBatchAidRequests(pendingEnvelopes).execute();

            if (response.isSuccessful()) {
                Log.d(TAG, "BATCH UPLOAD SUCCESSFUL! " + pendingEnvelopes.size() + " envelopes reached the center.");

                // 3. CONFLICT PROTECTION: Only delete the envelopes present in the list we just sent.
                // If new envelopes arrive via P2P during this process, they will remain safe in the DB!
                for (AidRequestEntity envelope : pendingEnvelopes) {
                    db.aidRequestDao().deleteRequest(envelope);
                }

                return Result.success();
            } else {
                Log.e(TAG, "Server rejected the batch payload. Error Code: " + response.code());
                // Retry later if a server error (e.g., 500) occurs
                return Result.retry();
            }

        } catch (Exception e) {
            Log.e(TAG, "Network error (Connection might have dropped): " + e.getMessage());
            // If an error occurs, nothing is deleted from the DB
            return Result.retry();
        }
    }
}