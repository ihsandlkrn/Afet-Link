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
import android.net.NetworkRequest;

import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.provider.Settings;
import androidx.core.app.NotificationCompat;

import msku.ceng.madlab.testing.localDataBase.AppDatabase;
import msku.ceng.madlab.testing.localDataBase.AidRequestEntity;
import msku.ceng.madlab.testing.model.AidRequest;
import msku.ceng.madlab.testing.network.NearbyConnectionManager;
import msku.ceng.madlab.testing.sync.SyncWorker;

import com.google.android.material.card.MaterialCardView;
import com.google.gson.Gson;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


public class HomeActivity extends AppCompatActivity {


    // 7/24 Real-time Network Radar to catch Dead Wi-Fi connections
    private ConnectivityManager.NetworkCallback networkCallback;
    private AlertDialog currentDeadWiFiDialog = null; // To prevent warning screen from showing multiple times
    private static final int REQUEST_CODE_REQUIRED_PERMISSIONS = 1;

    // NearbyManager referansı
    private NearbyConnectionManager nearbyManager;
    private MaterialCardView btnEmergency;
    private final ExecutorService databaseExecutor = Executors.newSingleThreadExecutor();


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        btnEmergency = findViewById(R.id.btnEmergency);
        //  Dead modem controller.
        createNotificationChannel();
        startRealTimeNetworkRadar();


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
                Toast.makeText(HomeActivity.this, "Offline Data Received! Processing...", Toast.LENGTH_SHORT).show();
                // Run database operations in the background thread to prevent app freezing
                databaseExecutor.execute(()->{
                    try {
                        Gson gson = new Gson();
                        String payloadString = jsonPayload.trim();
                        AppDatabase db = AppDatabase.getDatabase(HomeActivity.this);
                        //Control: is the incoming data List or a single Object.
                        if (payloadString.startsWith("[")){
                            // State 1: Incoming data is a List
                            java.lang.reflect.Type listType = new com.google.gson.reflect.TypeToken<java.util.List<AidRequestEntity>>(){}.getType();
                            java.util.List<AidRequestEntity> incomingList = gson.fromJson(payloadString, listType);

                            int newRecordCount = 0;
                            for (AidRequestEntity entity : incomingList){
                                // Check if the record already exists in the local database
                                if (!db.aidRequestDao().doesRequestExist(entity.requestId)){
                                    db.aidRequestDao().insertRequest(entity);
                                    newRecordCount++;
                                }
                            }
                            if (newRecordCount>0){
                                android.util.Log.d("MESH_NODE", "Toplu Eşleşme: " + newRecordCount + " YENİ kayıt eklendi!");
                                scheduleOfflineDataSync();// Sync with server
                                // If we write a new request to the db then send it to all devices(Viral Spread)
                                NearbyConnectionManager.getInstance(HomeActivity.this).sendDataToAll(payloadString);
                            }else {
                                android.util.Log.d("MESH_NODE", "Toplu Eşleşme: Gelen listedeki her şey zaten var. Çöpe atıldı.");
                            }




                        }else {
                            // State 2: Incoming data is a single object
                            AidRequest incomingRequest = gson.fromJson(payloadString, AidRequest.class);

                            // Map the model to our Room Database Entity
                            AidRequestEntity entity = new AidRequestEntity();
                            entity.requestId = incomingRequest.getRequestId();
                            entity.userId = incomingRequest.getUserId();
                            entity.timeStamp = incomingRequest.getTimestamp();
                            entity.description = incomingRequest.getDescription();
                            entity.urgency = incomingRequest.getUrgency();
                            entity.location = incomingRequest.getLocation();
                            entity.address = incomingRequest.getAddress();
                            entity.requestedPackagesJson = gson.toJson(incomingRequest.getRequestedPackages());

                            // CRITICAL STEP: Deduplication & Mesh Hopping Strategy
                            if (!db.aidRequestDao().doesRequestExist(entity.requestId)) {
                                // It's a brand new request! Save it to local storage.
                                db.aidRequestDao().insertRequest(entity);
                                android.util.Log.d("MESH_NODE", "Tekil Kayıt Eklendi: " + entity.requestId);

                                scheduleOfflineDataSync();

                                // Forward (Broadcast) this payload to other connected peers.
                                NearbyConnectionManager.getInstance(HomeActivity.this).sendDataToAll(payloadString);
                                android.util.Log.d("MESH_NODE", "Tekil paket komşulara fırlatıldı...");
                                //test for db
                                int totalRecords = db.aidRequestDao().getAllRequests().size();
                                android.util.Log.w("DATABASE_TEST", "VERİTABANINA ERİŞİM BAŞARILI! Şifre çözüldü. Toplam kayıt sayısı: " + totalRecords);
                            } else {
                                android.util.Log.d("MESH_NODE", "Yankı Önleme: Bu tekil mesaj zaten var, es geçildi.");
                            }
                        }

                    }catch (Exception e) {
                        android.util.Log.e("MESH_NODE", "Veri parse etme/kaydetme hatası: " + e.getMessage());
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
    /**
     * Starts a real-time listener that watches network changes WHILE the app is running.
     * If the user connects to a Dead Wi-Fi network dynamically, it catches it immediately.
     */
    /**
     * Creates the Notification Channel, which is required for Android 8.0 (Oreo) and above.
     */
    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            CharSequence name = "Network Alerts";
            String description = "Notifies the user about critical network conditions like dead routers.";
            int importance = NotificationManager.IMPORTANCE_HIGH; // HIGH importance enables heads-up (drop-down) notifications
            NotificationChannel channel = new NotificationChannel("NETWORK_ALERTS", name, importance);
            channel.setDescription(description);
            NotificationManager notificationManager = getSystemService(NotificationManager.class);
            if (notificationManager != null) {
                notificationManager.createNotificationChannel(channel);
            }
        }
    }

    /**
     * Shows a system-level push notification (even if the app is in the background).
     * Directs the user to the device's Wi-Fi settings when clicked.
     */
    private void showDeadWiFiNotification() {
        // Intent that opens Wi-Fi settings when the notification is tapped
        Intent intent = new Intent(Settings.ACTION_WIFI_SETTINGS);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, "NETWORK_ALERTS")
                .setSmallIcon(android.R.drawable.ic_dialog_alert) // Can be replaced with your own app icon (e.g., R.drawable.ic_launcher_foreground)
                .setContentTitle("⚠️ Critical Network Alert")
                .setContentText("Connected to a Wi-Fi network without internet. Tap to disconnect!")
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText("You are connected to a 'Dead' Wi-Fi router. For AfetLink to communicate with nearby devices via Mesh Network, please tap here to open Wi-Fi settings and FORGET this network."))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true) // Remove the notification after it's clicked
                .setContentIntent(pendingIntent); // Navigate to Wi-Fi settings on click

        NotificationManager notificationManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (notificationManager != null) {
            notificationManager.notify(1001, builder.build());
        }
    }

    /**
     * Starts a real-time listener that watches network changes WHILE the app is running.
     * If the user connects to a Dead Wi-Fi network dynamically, it catches it immediately.
     */
    private void startRealTimeNetworkRadar() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;

        // Specify that we only want to listen for Wi-Fi network changes
        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build();

        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onCapabilitiesChanged(@NonNull Network network, @NonNull NetworkCapabilities networkCapabilities) {
                super.onCapabilitiesChanged(network, networkCapabilities);

                // Connected to Wi-Fi. But is the internet connection validated? (Ping test)
                boolean hasRealInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);

                if (!hasRealInternet) {
                    // Connected to a dead network! Show the heads-up notification.
                    runOnUiThread(() -> {
                        showDeadWiFiNotification();
                        android.util.Log.e("MESH_NODE", "REAL-TIME RADAR: Dead Wi-Fi Trap caught! Notification sent.");
                    });
                }
            }
        };

        cm.registerNetworkCallback(request, networkCallback);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Unregister the radar when the app closes to prevent battery drain and memory leaks
        if (networkCallback != null) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                cm.unregisterNetworkCallback(networkCallback);
            }
        }
    }

}