package msku.ceng.madlab.testing;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.work.Constraints;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.ExistingWorkPolicy;

import msku.ceng.madlab.testing.localDataBase.AppDatabase;
import msku.ceng.madlab.testing.localDataBase.AidRequestEntity;
import msku.ceng.madlab.testing.model.AidRequest;
import msku.ceng.madlab.testing.network.NearbyConnectionManager;
import msku.ceng.madlab.testing.sync.SyncWorker;

import com.google.android.material.card.MaterialCardView;
import com.google.gson.Gson;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import java.util.HashSet;
import java.util.Set;


public class HomeActivity extends AppCompatActivity {

    private static final int REQUEST_CODE_REQUIRED_PERMISSIONS = 1;

    // NearbyManager referansı
    private NearbyConnectionManager nearbyManager;
    private MaterialCardView btnEmergency;
    private final ExecutorService databaseExecutor = Executors.newSingleThreadExecutor();

    //We creat a HashSet.



    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        btnEmergency = findViewById(R.id.btnEmergency);

        //1- Launches the Request Aid Activity
        btnEmergency.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = new Intent(HomeActivity.this, RequestAidActivity.class);
                startActivity(intent);
            }
        });

        //2-Starts Nearby Manager
        nearbyManager = NearbyConnectionManager.getInstance(this);

        //3- Checks THE permissions
        if (!hasPermissions(this,getRequiredPermissions())){
            // Gets the permissions
            ActivityCompat.requestPermissions(this,getRequiredPermissions(),REQUEST_CODE_REQUIRED_PERMISSIONS);
        }else {
            startNearbyOperation();
        }

        //4- Listens the incoming datas
        nearbyManager.setDataListener(new NearbyConnectionManager.NearbyDataListener() {
            @Override
            public void onDataReceived(String jsonPayload) {

                // Show visual feedback to the user
                Toast.makeText(HomeActivity.this, "Offline Request Received! Processing...", Toast.LENGTH_SHORT).show();

                // Run database operations in the background thread to prevent app freezing
                databaseExecutor.execute(() -> {
                    try {
                        Gson gson = new Gson();

                        // 1. Parse JSON string back to an AidRequest model object
                        AidRequest incomingRequest = gson.fromJson(jsonPayload, AidRequest.class);

                        // 2. Map the model to our Room Database Entity
                        AidRequestEntity entity = new AidRequestEntity();
                        entity.requestId = incomingRequest.getRequestId();
                        entity.userId = incomingRequest.getUserId();
                        entity.timeStamp = incomingRequest.getTimestamp();
                        entity.description = incomingRequest.getDescription();
                        entity.urgency = incomingRequest.getUrgency();
                        entity.location = incomingRequest.getLocation();
                        entity.address = incomingRequest.getAddress();

                        // Convert the list of packages (List<String>) back into a JSON string for easy SQLite storage
                        entity.requestedPackagesJson = gson.toJson(incomingRequest.getRequestedPackages());

                        // 3. Access the local database
                        AppDatabase db = AppDatabase.getDatabase(getApplicationContext());

                        // 4. CRITICAL STEP: Deduplication & Mesh Hopping Strategy
                        if (!db.aidRequestDao().doesRequestExist(entity.requestId)) {

                            // It's a brand new request! Save it to local storage.
                            db.aidRequestDao().insertRequest(entity);
                            android.util.Log.d("MESH_NODE", "Saved to Local DB: " + entity.requestId);

                            // VERİTABANINA KAYIT YAPILDIĞI AN İŞÇİYİ PUSUYA YATIR:
                            scheduleOfflineDataSync();

                            // Forward (Broadcast) this payload to other connected peers.
                            NearbyConnectionManager.getInstance(HomeActivity.this).sendDataToAll(jsonPayload);
                            android.util.Log.d("MESH_NODE", "Forwarding payload to neighbors...");

                        } else {
                            // We already have this request in our database.
                            // Do not save it again, and do NOT forward it (prevents infinite network loops).
                            android.util.Log.d("MESH_NODE", "Duplicate request ignored: " + entity.requestId);
                        }

                    } catch (Exception e) {
                        android.util.Log.e("MESH_NODE", "Error parsing or saving incoming payload: " + e.getMessage());
                    }
                });
            }
        });

    }
    //Controls the incoming data

    /**
     * Schedules a background worker to sync local database records to the server.
     * The worker will wait in the background until an active internet connection (Wi-Fi or Cellular) is available.
     */
    public void scheduleOfflineDataSync() {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED) // Any internet connection (Mobile or Wi-Fi)
                .build();

        OneTimeWorkRequest syncRequest = new OneTimeWorkRequest.Builder(SyncWorker.class)
                .setConstraints(constraints)
                .build();

        // Enqueue the work. If it's already waiting, REPLACE it to reset the constraints.
        WorkManager.getInstance(getApplicationContext()).enqueueUniqueWork(
                "OfflineDataSync",
                ExistingWorkPolicy.REPLACE,
                syncRequest
        );
        android.util.Log.d("SYNC_MANAGER", "Sync job scheduled. Waiting for internet connection...");
    }



    /**
     * İzinler verildikten sonra çalışacak asıl kod.
     */
    private void startNearbyOperation() {
        // Parantezlerin içi tamamen BOŞ olmalı!
        nearbyManager.startAdvertising();
        nearbyManager.startDiscovery();
    }

    /**
     * Android sürümüne göre hangi izinlerin gerektiğini belirler.
     */
    private String[] getRequiredPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_ADVERTISE,
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.NEARBY_WIFI_DEVICES
            };
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return new String[]{
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_ADVERTISE,
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.ACCESS_FINE_LOCATION
            };
        } else {
            return new String[]{
                    Manifest.permission.BLUETOOTH,
                    Manifest.permission.BLUETOOTH_ADMIN,
                    Manifest.permission.ACCESS_FINE_LOCATION
            };
        }
    }

    /**
     * İzinlerin verilip verilmediğini kontrol eden yardımcı metot.
     */
    public static boolean hasPermissions(Context context, String... permissions) {
        for (String permission : permissions) {
            if (ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    /**
     * Kullanıcı pencereden "İzin Ver" veya "Reddet" dediğinde burası çalışır.
     */
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CODE_REQUIRED_PERMISSIONS) {
            boolean allGranted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) allGranted = false;
            }
            if (allGranted) startNearbyOperation();
        }
    }
}