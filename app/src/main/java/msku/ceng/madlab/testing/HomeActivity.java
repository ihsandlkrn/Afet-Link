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
                // Run database operations in the background thread to prevent app freezing
                databaseExecutor.execute(()->{
                    try {
                        Gson gson = new Gson();
                        String payloadString = jsonPayload.trim();
                        AppDatabase db = AppDatabase.getDatabase(HomeActivity.this);

                        //Control: is the incoming data List or a single Object.
                        if (payloadString.startsWith("[")){
                            // State 1: Incoming data is a List of Envelopes
                            java.lang.reflect.Type listType = new com.google.gson.reflect.TypeToken<java.util.List<AidRequestEntity>>(){}.getType();
                            java.util.List<AidRequestEntity> incomingList = gson.fromJson(payloadString, listType);

                            int newRecordCount = 0;
                            for (AidRequestEntity envelope : incomingList){
                                // Zarfın DIŞINA (requestId) bakarak Yankı Önleme
                                if (!db.aidRequestDao().doesRequestExist(envelope.requestId)){
                                    db.aidRequestDao().insertRequest(envelope);
                                    newRecordCount++;
                                }
                            }
                            if (newRecordCount > 0){
                                android.util.Log.d("MESH_NODE", "Toplu Eşleşme: " + newRecordCount + " YENİ zarf eklendi!");
                                scheduleOfflineDataSync();
                                NearbyConnectionManager.getInstance(HomeActivity.this).sendDataToAll(payloadString);
                            }

                        } else {
                            // State 2: Incoming data is a SINGLE ENVELOPE (AidRequestEntity)
                            // ARTIK AidRequest.class DEĞİL, DOĞRUDAN AidRequestEntity.class OLARAK PARSE EDİYORUZ
                            AidRequestEntity incomingEnvelope = gson.fromJson(payloadString, AidRequestEntity.class);

                            // SADECE ZARFIN DIŞINI (requestId) OKUYORUZ, İÇİNİ BİLMİYORUZ!
                            if (!db.aidRequestDao().doesRequestExist(incomingEnvelope.requestId)) {
                                // Yeni bir zarf, hemen kaydet
                                db.aidRequestDao().insertRequest(incomingEnvelope);
                                android.util.Log.d("MESH_NODE", "Tekil Zarf Eklendi: " + incomingEnvelope.requestId);

                                scheduleOfflineDataSync();

                                // Zarfı diğer komşulara da fırlat (Viral Spread)
                                NearbyConnectionManager.getInstance(HomeActivity.this).sendDataToAll(payloadString);

                            } else {
                                android.util.Log.d("MESH_NODE", "Yankı Önleme: Bu zarf zaten var, es geçildi.");
                            }
                        }

                    }catch (Exception e) {
                        android.util.Log.e("MESH_NODE", "Zarf parse etme hatası: " + e.getMessage());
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
    /**
     * Schedules a background worker to sync local database records to the server.
     * Uses Expedited Work to force Android to run it immediately without battery delay.
     */
    public void scheduleOfflineDataSync() {
        Constraints constraints = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED) // İnternet zorunlu
                .build();

        OneTimeWorkRequest syncRequest = new OneTimeWorkRequest.Builder(SyncWorker.class)
                .setConstraints(constraints)
                // FIRST TOUCH: We tell the system that this is an "Urgent" task and that it shouldn't be delayed.
                .setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build();

        // 2. TOUCH: We use APPEND_OR_REPLACE instead of REPLACE.
        // This way, even if 10 packages arrive consecutively, they won't cancel each other; they'll queue up and be sent immediately!
        WorkManager.getInstance(getApplicationContext()).enqueueUniqueWork(
                "OfflineDataSync",
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                syncRequest
        );
        android.util.Log.d("SYNC_MANAGER", "Hızlandırılmış Sync görevi kuyruğa eklendi.");
    }



    /**
     * The actual code will run after the permissions are granted.
     */
    private void startNearbyOperation() {
        // Parantezlerin içi tamamen BOŞ olmalı!
        nearbyManager.startAdvertising();
        nearbyManager.startDiscovery();
    }

    /**
     * It determines which permissions are required based on your Android version.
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
     * An auxiliary method for checking whether permissions have been granted.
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
     * This works when the user clicks "Allow" or "Deny" in the window.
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