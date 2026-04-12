package msku.ceng.madlab.testing.network;

import android.content.Context;
import android.util.Log;
import android.widget.Toast;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.google.android.gms.nearby.Nearby;
import com.google.android.gms.nearby.connection.AdvertisingOptions;
import com.google.android.gms.nearby.connection.ConnectionInfo;
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback;
import com.google.android.gms.nearby.connection.ConnectionResolution;
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes;
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo;
import com.google.android.gms.nearby.connection.DiscoveryOptions;
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback;
import com.google.android.gms.nearby.connection.Payload;
import com.google.android.gms.nearby.connection.PayloadCallback;
import com.google.android.gms.nearby.connection.PayloadTransferUpdate;
import com.google.android.gms.nearby.connection.Strategy;
import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import msku.ceng.madlab.testing.localDataBase.AidRequestEntity;
import msku.ceng.madlab.testing.localDataBase.AppDatabase;

public class NearbyConnectionManager {
    private static final String TAG = "NearbyManager";
    private static final String SERVICE_ID = "msku.ceng.madlab.testing.P2P_CLUSTER";

    // Unique id for the device (Örn: 4582)
    private final int myDeviceId = new java.util.Random().nextInt(10000);
    // Discovery name(Örn: "Afetzede-4582")
    private final String myDeviceName = "Afetzede-" + myDeviceId;

    private static NearbyConnectionManager instance;
    private final Context context;
    private final Set<String> connectedEndpoints = new HashSet<>();
    private final Handler mainHandler;

    // Background thread executor for database read operations
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();

    // Dinleyici değişkeni
    private NearbyDataListener dataListener;

    private NearbyConnectionManager(Context context) {
        this.context = context.getApplicationContext();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public static synchronized NearbyConnectionManager getInstance(Context context) {
        if (instance == null) {
            instance = new NearbyConnectionManager(context);
        }
        return instance;
    }

    // --- BAĞLANTI DİNLEYİCİSİ ---
    private final ConnectionLifecycleCallback connectionLifecycleCallback = new ConnectionLifecycleCallback() {
        @Override
        public void onConnectionInitiated(@NonNull String endpointId, @NonNull ConnectionInfo info) {
            Log.d(TAG, "1. AŞAMA: Bağlantı isteği geldi. Cihaz: " + info.getEndpointName());
            // Otomatik el sıkışma (Kullanıcı onayı beklemeden kabul et)
            Nearby.getConnectionsClient(context).acceptConnection(endpointId, payloadCallback);
        }

        @Override
        public void onConnectionResult(@NonNull String endpointId, @NonNull ConnectionResolution result) {
            switch (result.getStatus().getStatusCode()) {
                case ConnectionsStatusCodes.STATUS_OK:
                    // 2. AŞAMA: Bağlantı kesin olarak kuruldu!
                    connectedEndpoints.add(endpointId);
                    Log.d(TAG, "2. AŞAMA: BAĞLANTI BAŞARILI! ✅ Cihaz ID: " + endpointId);

                    // Ekranda yeşil onaylı mesaj göster
                    showToast("P2P Ağına Bağlanıldı! 🟢");

                    // Local DB'yi yeni cihazla senkronize et
                    syncDatabaseWithNewDevice(endpointId);
                    break;

                case ConnectionsStatusCodes.STATUS_CONNECTION_REJECTED:
                    Log.e(TAG, "Bağlantı reddedildi ❌: " + endpointId);
                    break;

                case ConnectionsStatusCodes.STATUS_ERROR:
                    Log.e(TAG, "Bağlantı hatası ⚠️: " + endpointId);
                    break;

                default:
                    Log.w(TAG, "Bilinmeyen bağlantı durumu: " + result.getStatus().getStatusCode());
            }
        }

        @Override
        public void onDisconnected(@NonNull String endpointId) {
            // 3. Device out of range or connection lost
            connectedEndpoints.remove(endpointId);
            Log.w(TAG, "Bağlantı KOPTU 🔴: " + endpointId);
            showToast("P2P Bağlantısı Koptu 🔴");

            // 1. Google API deletes the device (Ghost Connection removal).
            Nearby.getConnectionsClient(context).disconnectFromEndpoint(endpointId);

            // 2. If we lose connection with all devices, stop and restart after 2s
            if (connectedEndpoints.isEmpty()) {
                Log.d(TAG, "Ağdaki herkes gitti. Antenler temizleniyor ve 2 saniye sonra yeniden başlatılacak...");

                Nearby.getConnectionsClient(context).stopDiscovery();
                Nearby.getConnectionsClient(context).stopAdvertising();

                mainHandler.postDelayed(() -> {
                    Log.d(TAG, "Antenler dinlendi. Tarama ve Yayın yeniden başlatılıyor...");
                    startAdvertising();
                    startDiscovery();
                }, 2000);
            }
        }
    };

    // --- LİSTENER FOR DISCOVERY (CİHAZ BULMA) ---
    private final EndpointDiscoveryCallback endpointDiscoveryCallback = new EndpointDiscoveryCallback() {
        @Override
        public void onEndpointFound(@NonNull String endpointId, @NonNull DiscoveredEndpointInfo info) {
            String remoteDeviceName = info.getEndpointName(); // Örn: "Afetzede-8193"
            Log.d(TAG, "Cihaz Bulundu! " + remoteDeviceName + " (ID: " + endpointId + ")");

            // Random delay of 1.5 to 4.5 seconds to prevent collisions.
            int randomDelayMillis = new java.util.Random().nextInt(3000) + 1500;
            Log.d(TAG, "Çarpışmayı önlemek için " + randomDelayMillis + "ms bekleniyor...");

            mainHandler.postDelayed(() -> {
                // If we've already connected during this waiting period, cancel the process.
                if (connectedEndpoints.contains(endpointId)) {
                    Log.d(TAG, "⚠️ Zaten bu cihaza bağlandık. Yeni istek iptal edildi -> " + endpointId);
                    return;
                }

                try {
                    int remoteDeviceId = Integer.parseInt(remoteDeviceName.replace("Afetzede-", ""));

                    // TIE-BREAKER (Kravat Çözücü) MANTIĞI
                    if (myDeviceId > remoteDeviceId) {
                        Log.d(TAG, "Benim ID'm (" + myDeviceId + ") daha büyük. Bağlantı isteği fırlatılıyor -> " + endpointId);

                        Nearby.getConnectionsClient(context)
                                .requestConnection(myDeviceName, endpointId, connectionLifecycleCallback)
                                .addOnSuccessListener(unused -> Log.d(TAG, "✅ Bağlantı isteği BAŞARIYLA iletildi!"))
                                .addOnFailureListener(e -> {
                                    if (e.getMessage() != null && e.getMessage().contains("8003")) {
                                        Log.w(TAG, "✅ Karşı taraf bize bağlanıyor (8003). İsteğe gerek kalmadı.");
                                    } else {
                                        Log.e(TAG, "❌ İstek Hatası: " + e.getMessage());
                                    }
                                });
                    } else {
                        Log.d(TAG, "Benim ID'm (" + myDeviceId + ") daha küçük. Karşıdan gelen isteği BEKLİYORUM...");
                    }

                } catch (Exception e) {
                    Log.e(TAG, "İsim parse edilemedi, klasik istek atılıyor: " + e.getMessage());
                    Nearby.getConnectionsClient(context).requestConnection(myDeviceName, endpointId, connectionLifecycleCallback);
                }
            }, randomDelayMillis);
        }

        @Override
        public void onEndpointLost(@NonNull String endpointId) {
            Log.d(TAG, "Cihaz Kaybedildi: " + endpointId);

        }
    };

    // --- PAYLOAD LISTENER ---
    private final PayloadCallback payloadCallback = new PayloadCallback() {
        @Override
        public void onPayloadReceived(@NonNull String endpointId, @NonNull Payload payload) {
            if (payload.getType() == Payload.Type.BYTES) {
                byte[] bytes = payload.asBytes();
                if (bytes != null) {
                    // 1. Convert the incoming bytes from the air into encrypted ciphertext first
                    String encryptedJson = new String(bytes, StandardCharsets.UTF_8);

                    // 2. DECRYPT the encrypted text using our AES algorithm
                    String decryptedJson = msku.ceng.madlab.testing.security.SecurityUtil.decrypt(encryptedJson);

                    if (decryptedJson != null) {
                        // Decryption successful!
                        Log.d(TAG, "YENİ VERİ ALINDI VE ÇÖZÜLDÜ 🔓: " + decryptedJson);
                        showToast("Çevrimdışı Yeni Bir Mesaj Alındı! 📩");

                        if (dataListener != null) {
                            mainHandler.post(() -> dataListener.onDataReceived(decryptedJson));
                        }
                    } else {
                        // Decryption failed! (Hacker interference or corrupted packet)
                        Log.e(TAG, "Gelen verinin şifresi çözülemedi! (Güvenlik ihlali veya bozuk paket) ⚠️");
                    }
                }
            }
        }

        @Override
        public void onPayloadTransferUpdate(@NonNull String endpointId, @NonNull PayloadTransferUpdate update) {
            if (update.getStatus() == PayloadTransferUpdate.Status.SUCCESS) {
                Log.d(TAG, "Şifreli veri başarıyla GÖNDERİLDİ 🚀");
            }
        }
    };

    // --- YAYINCI (ADVERTISER) BAŞLAT ---
    public void startAdvertising() {
        AdvertisingOptions advertisingOptions = new AdvertisingOptions.Builder()
                .setStrategy(Strategy.P2P_CLUSTER)
                .build();

        Nearby.getConnectionsClient(context)
                .startAdvertising(myDeviceName, SERVICE_ID, connectionLifecycleCallback, advertisingOptions)
                .addOnSuccessListener(unused -> Log.d(TAG, "Advertising started as: " + myDeviceName))
                .addOnFailureListener(e -> Log.e(TAG, "Advertising failed", e));
    }

    // --- KEŞFEDİCİ (DISCOVERER) BAŞLAT ---
    public void startDiscovery() {
        DiscoveryOptions discoveryOptions = new DiscoveryOptions.Builder()
                .setStrategy(Strategy.P2P_CLUSTER)
                .build();

        Nearby.getConnectionsClient(context)
                .startDiscovery(SERVICE_ID, endpointDiscoveryCallback, discoveryOptions)
                .addOnSuccessListener(unused -> Log.d(TAG, "Discovery started..."))
                .addOnFailureListener(e -> Log.e(TAG, "Discovery failed", e));
    }

    // --- BROADCAST DATA TO ALL CONNECTED PEERS ---
    public void sendDataToAll(String jsonData) {
        if (connectedEndpoints.isEmpty()) {
            Log.e(TAG, "Hiç bağlı cihaz yok! Veri gönderilemedi.");
            showToast("Bağlı cihaz yok, gönderim başarısız! ⚠️");
            return;
        }

        // 1. Encrypt the JSON data with AES before broadcasting!
        String encryptedData = msku.ceng.madlab.testing.security.SecurityUtil.encrypt(jsonData);
        //!!!!!!delete this later
        Log.w(TAG, "GİDEN ŞİFRELİ PAKET (Bunu kimse okuyamaz): " + encryptedData);

        if (encryptedData == null) {
            Log.e(TAG, "Şifreleme başarısız oldu, veri gönderilmiyor! ❌");
            return;
        }

        // 2. Convert the encrypted ciphertext into bytes and broadcast
        Payload payload = Payload.fromBytes(encryptedData.getBytes(StandardCharsets.UTF_8));
        for (String endpoint : connectedEndpoints) {
            Nearby.getConnectionsClient(context).sendPayload(endpoint, payload);
            Log.d(TAG, "ŞİFRELİ Veri şuraya fırlatılıyor -> " + endpoint);
        }
        showToast("Şifreli veri etraftaki cihazlara gönderiliyor... 🚀");
    }

    private void syncDatabaseWithNewDevice(String newEndpointId){
        dbExecutor.execute(()->{
            try {
                // 1. Fetch all records from Local DB
                AppDatabase db = AppDatabase.getDatabase(context);
                List<AidRequestEntity> allRequests = db.aidRequestDao().getAllRequests();
                if (allRequests == null || allRequests.isEmpty()){
                    Log.d(TAG, "Yerel DB boş. " + newEndpointId + " ile senkronize edilecek geçmiş veri yok.");
                    return;
                }

                // 2. Convert the entire list of requests to a JSON Array
                Gson gson = new Gson();
                String batchJsonPayload = gson.toJson(allRequests);

                // 3. ENCRYPT the huge JSON list with AES before sending!
                String encryptedBatch = msku.ceng.madlab.testing.security.SecurityUtil.encrypt(batchJsonPayload);

                if (encryptedBatch != null) {
                    Payload payload = Payload.fromBytes(encryptedBatch.getBytes(StandardCharsets.UTF_8));
                    Nearby.getConnectionsClient(context).sendPayload(newEndpointId, payload);
                    Log.d(TAG, "SENKRONİZASYON: ŞİFRELİ " + allRequests.size() + " kayıt şuraya gönderildi -> " + newEndpointId);
                }
            }catch (Exception e){
                Log.e(TAG, "Yeni cihazla veritabanı senkronizasyon hatası: " + e.getMessage());
            }
        });
    }

    // Güvenli bir şekilde Toast göstermek için yardımcı metod
    private void showToast(String message) {
        mainHandler.post(() -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show());
    }

    // 1. Dinleyici (Listener) Arayüzü
    public interface NearbyDataListener {
        void onDataReceived(String jsonPayload);
    }

    // 3. Dinleyiciyi ayarlama metodu
    public void setDataListener(NearbyDataListener listener) {
        this.dataListener = listener;
    }
}