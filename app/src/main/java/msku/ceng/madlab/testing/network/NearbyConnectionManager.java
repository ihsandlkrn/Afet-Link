package msku.ceng.madlab.testing.network;

import android.content.Context;
import android.util.Log;
import android.widget.Toast; // Ekranda mesaj göstermek için eklendi
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import com.google.android.gms.nearby.Nearby;
import com.google.android.gms.nearby.connection.AdvertisingOptions;
import com.google.android.gms.nearby.connection.ConnectionInfo;
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback;
import com.google.android.gms.nearby.connection.ConnectionResolution;
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes; // Bağlantı durumlarını kontrol etmek için eklendi
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo;
import com.google.android.gms.nearby.connection.DiscoveryOptions;
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback;
import com.google.android.gms.nearby.connection.Payload;
import com.google.android.gms.nearby.connection.PayloadCallback;
import com.google.android.gms.nearby.connection.PayloadTransferUpdate;
import com.google.android.gms.nearby.connection.Strategy;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

public class NearbyConnectionManager {
    private static final String TAG = "NearbyManager";
    private static final String SERVICE_ID = "msku.ceng.madlab.testing.P2P_CLUSTER";

    private static NearbyConnectionManager instance;
    private final Context context;
    private final Set<String> connectedEndpoints = new HashSet<>();
    private final Handler mainHandler; // Toast mesajlarının UI thread'de güvenle çalışması için eklendi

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

    // --- BAĞLANTI DİNLEYİCİSİ (GÜNCELLENEN KISIM) ---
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
            // 3. AŞAMA: Cihaz menzilden çıktı veya koptu.
            connectedEndpoints.remove(endpointId);
            Log.w(TAG, "Bağlantı KOPTU 🔴: " + endpointId);

            // Ekranda kopmayı göster
            showToast("P2P Bağlantısı Koptu 🔴");
        }
    };

    // --- CİHAZ BULMA DİNLEYİCİSİ ---
    private final EndpointDiscoveryCallback endpointDiscoveryCallback = new EndpointDiscoveryCallback() {
        @Override
        public void onEndpointFound(@NonNull String endpointId, @NonNull DiscoveredEndpointInfo info) {
            Log.d(TAG, "Cihaz Bulundu! Bağlantı başlatılıyor: " + info.getEndpointName());
            Nearby.getConnectionsClient(context).requestConnection("Afetzede-Cihaz", endpointId, connectionLifecycleCallback);
        }

        @Override
        public void onEndpointLost(@NonNull String endpointId) {
            Log.d(TAG, "Cihaz Kaybedildi (Menzil dışı): " + endpointId);
        }
    };

    // --- VERİ (PAYLOAD) DİNLEYİCİSİ ---
    private final PayloadCallback payloadCallback = new PayloadCallback() {
        @Override
        public void onPayloadReceived(@NonNull String endpointId, @NonNull Payload payload) {
            if (payload.getType() == Payload.Type.BYTES) {
                byte[] bytes = payload.asBytes();
                if (bytes != null) {
                    String json = new String(bytes, StandardCharsets.UTF_8);
                    Log.d(TAG, "YENİ VERİ ALINDI 📩: " + json);
                    showToast("Çevrimdışı Yeni Bir Mesaj Alındı! 📩");

                    // YENİ EKLENEN KISIM: Veriyi HomeActivity'ye (Ekrana) yolla
                    if (dataListener != null) {
                        // Uygulama çökmesin diye Main Thread (Arayüz) üzerinden gönderiyoruz
                        mainHandler.post(() -> dataListener.onDataReceived(json));
                    }
                }
            }
        }

        @Override
        public void onPayloadTransferUpdate(@NonNull String endpointId, @NonNull PayloadTransferUpdate update) {
            if (update.getStatus() == PayloadTransferUpdate.Status.SUCCESS) {
                Log.d(TAG, "Veri başarıyla GÖNDERİLDİ 🚀");
            }
        }
    };

    // --- YAYINCI (ADVERTISER) BAŞLAT ---
    public void startAdvertising() {
        AdvertisingOptions options = new AdvertisingOptions.Builder()
                .setStrategy(Strategy.P2P_CLUSTER)
                .build();

        Nearby.getConnectionsClient(context)
                .startAdvertising("Afetzede-Cihaz", SERVICE_ID, connectionLifecycleCallback, options)
                .addOnSuccessListener(unused -> Log.d(TAG, "Advertising started..."))
                .addOnFailureListener(e -> Log.e(TAG, "Advertising failed", e));
    }

    // --- KEŞFEDİCİ (DISCOVERER) BAŞLAT ---
    public void startDiscovery() {
        DiscoveryOptions options = new DiscoveryOptions.Builder()
                .setStrategy(Strategy.P2P_CLUSTER)
                .build();

        Nearby.getConnectionsClient(context)
                .startDiscovery(SERVICE_ID, endpointDiscoveryCallback, options)
                .addOnSuccessListener(unused -> Log.d(TAG, "Discovery started..."))
                .addOnFailureListener(e -> Log.e(TAG, "Discovery failed", e));
    }

    // --- AĞDAKİ HERKESE VERİ GÖNDER ---
    public void sendDataToAll(String jsonData) {
        if (connectedEndpoints.isEmpty()) {
            Log.e(TAG, "Hiç bağlı cihaz yok! Veri gönderilemedi.");
            showToast("Bağlı cihaz yok, gönderim başarısız! ⚠️");
            return;
        }

        Payload payload = Payload.fromBytes(jsonData.getBytes(StandardCharsets.UTF_8));
        for (String endpoint : connectedEndpoints) {
            Nearby.getConnectionsClient(context).sendPayload(endpoint, payload);
            Log.d(TAG, "Veri şuraya fırlatılıyor -> " + endpoint);
        }
        showToast("Veri etraftaki cihazlara gönderiliyor... 🚀");
    }

    // Güvenli bir şekilde Toast göstermek için yardımcı metod
    private void showToast(String message) {
        mainHandler.post(() -> Toast.makeText(context, message, Toast.LENGTH_SHORT).show());
    }

    // 1. Dinleyici (Listener) Arayüzü: HomeActivity bu sayede gelen mesajı duyacak
    public interface NearbyDataListener {
        void onDataReceived(String jsonPayload);
    }

    // 2. Dinleyici değişkeni
    private NearbyDataListener dataListener;

    // 3. Dinleyiciyi ayarlama metodu (HomeActivity'deki hatayı bu çözecek)
    public void setDataListener(NearbyDataListener listener) {
        this.dataListener = listener;
    }
}