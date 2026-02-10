package msku.ceng.madlab.testing.network;

import android.content.Context;
import android.util.Log;
import androidx.annotation.NonNull;

import com.google.android.gms.nearby.Nearby;
import com.google.android.gms.nearby.connection.AdvertisingOptions;
import com.google.android.gms.nearby.connection.ConnectionInfo;
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback;
import com.google.android.gms.nearby.connection.ConnectionResolution;
import com.google.android.gms.nearby.connection.ConnectionsClient;
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes;
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo;
import com.google.android.gms.nearby.connection.DiscoveryOptions;
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback;
import com.google.android.gms.nearby.connection.Payload;
import com.google.android.gms.nearby.connection.PayloadCallback;
import com.google.android.gms.nearby.connection.PayloadTransferUpdate;
import com.google.android.gms.nearby.connection.Strategy;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Manages Google Nearby Connections API logic for AfetLink.
 * Uses P2P_CLUSTER strategy for M-to-N mesh networking.
 */
public class NearbyConnectionManager {

    private static final String TAG = "NearbyManager";

    // ID.
    private static final String SERVICE_ID = "com.afetlink.app";

    // P2P_CLUSTER stratejisi
    private static final Strategy STRATEGY = Strategy.P2P_CLUSTER;

    private static NearbyConnectionManager instance;
    private final ConnectionsClient connectionsClient;
    private final List<String> connectedEndpoints = new ArrayList<>();

    // Veri geldiğinde Activity'ye haber vermek için arayüz
    private NearbyDataListener dataListener;

    // Singleton Yapısı
    private NearbyConnectionManager(Context context) {
        this.connectionsClient = Nearby.getConnectionsClient(context);
    }

    public static synchronized NearbyConnectionManager getInstance(Context context) {
        if (instance == null) {
            instance = new NearbyConnectionManager(context);
        }
        return instance;
    }

    public void setDataListener(NearbyDataListener listener) {
        this.dataListener = listener;
    }

    /**
     * 1. YAYINCI OL (ADVERTISER)
     * "Ben buradayım, bağlanabilirsiniz" der.
     * @param nickname Cihazın ağda görünen ismi (Örn: Ahmet - Afetzede)
     */
    public void startAdvertising(String nickname) {
        AdvertisingOptions advertisingOptions = new AdvertisingOptions.Builder()
                .setStrategy(STRATEGY)
                .build();

        connectionsClient.startAdvertising(
                        nickname,
                        SERVICE_ID,
                        connectionLifecycleCallback,
                        advertisingOptions
                )
                .addOnSuccessListener((Void unused) -> Log.d(TAG, "Advertising started..."))
                .addOnFailureListener((Exception e) -> Log.e(TAG, "Advertising failed: ", e));
    }

    /**
     * 2. KEŞİFÇİ OL (DISCOVERER)
     * "Çevrede AfetLink kullanan var mı?" diye arar.
     */
    public void startDiscovery() {
        DiscoveryOptions discoveryOptions = new DiscoveryOptions.Builder()
                .setStrategy(STRATEGY)
                .build();

        connectionsClient.startDiscovery(
                        SERVICE_ID,
                        endpointDiscoveryCallback,
                        discoveryOptions
                )
                .addOnSuccessListener((Void unused) -> Log.d(TAG, "Discovery started..."))
                .addOnFailureListener((Exception e) -> Log.e(TAG, "Discovery failed: ", e));
    }

    /**
     * 3. VERİ GÖNDER
     * Bağlı olan TÜM cihazlara mesajı iletir.
     */
    public void sendDataToAll(String message) {
        if (connectedEndpoints.isEmpty()) return;

        // String -> Byte -> Payload dönüşümü
        Payload payload = Payload.fromBytes(message.getBytes(StandardCharsets.UTF_8));

        connectionsClient.sendPayload(connectedEndpoints, payload)
                .addOnFailureListener(e -> Log.e(TAG, "Send failed", e));
    }

    public void stopAll() {
        connectionsClient.stopAdvertising();
        connectionsClient.stopDiscovery();
        connectionsClient.stopAllEndpoints();
        connectedEndpoints.clear();
    }

    // --- CALLBACKS (OLAY DİNLEYİCİLERİ) ---

    // A. Cihaz Bulunduğunda Tetiklenir (Sadece Discoverer için)
    private final EndpointDiscoveryCallback endpointDiscoveryCallback = new EndpointDiscoveryCallback() {
        @Override
        public void onEndpointFound(@NonNull String endpointId, @NonNull DiscoveredEndpointInfo info) {
            Log.d(TAG, "Endpoint found: " + info.getEndpointName());
            // Afet durumunda onay beklemeden OTOMATİK bağlantı isteği atıyoruz.
            connectionsClient.requestConnection(info.getEndpointName(), endpointId, connectionLifecycleCallback);
        }

        @Override
        public void onEndpointLost(@NonNull String endpointId) {
            Log.d(TAG, "Endpoint lost: " + endpointId);
        }
    };

    // B. Bağlantı Süreci (Handshake)
    private final ConnectionLifecycleCallback connectionLifecycleCallback = new ConnectionLifecycleCallback() {
        @Override
        public void onConnectionInitiated(@org.jspecify.annotations.NonNull String endpointId, @NonNull ConnectionInfo info) {
            Log.d(TAG, "Connection initiated with: " + info.getEndpointName());
            // Gelen bağlantıyı OTOMATİK kabul ediyoruz.
            connectionsClient.acceptConnection(endpointId, payloadCallback);
        }

        @Override
        public void onConnectionResult(@NonNull String endpointId, @NonNull ConnectionResolution result) {
            if (result.getStatus().getStatusCode() == ConnectionsStatusCodes.STATUS_OK) {
                Log.d(TAG, "Connected to: " + endpointId);
                connectedEndpoints.add(endpointId);
                if (dataListener != null) dataListener.onConnectionStatusChanged("Connected: " + endpointId);
            } else {
                Log.e(TAG, "Connection failed. Code: " + result.getStatus().getStatusCode());
            }
        }

        @Override
        public void onDisconnected(@NonNull String endpointId) {
            Log.d(TAG, "Disconnected from: " + endpointId);
            connectedEndpoints.remove(endpointId);
            if (dataListener != null) dataListener.onConnectionStatusChanged("Disconnected");
        }
    };

    // C. Veri Geldiğinde (Payload)
    private final PayloadCallback payloadCallback = new PayloadCallback() {
        @Override
        public void onPayloadReceived(@NonNull String endpointId, @NonNull Payload payload) {
            if (payload.getType() == Payload.Type.BYTES) {
                String receivedMessage = new String(payload.asBytes(), StandardCharsets.UTF_8);
                Log.d(TAG, "Payload received: " + receivedMessage);

                // Gelen veriyi Activity'ye (veya Store & Forward mantığına) pasla
                if (dataListener != null) {
                    dataListener.onDataReceived(receivedMessage);
                }
            }
        }

        @Override
        public void onPayloadTransferUpdate(@NonNull String endpointId, @NonNull PayloadTransferUpdate update) {
            // Veri transferinin yüzdesi burada takip edilebilir (büyük dosyalar için)
        }
    };

    // Arayüz (Interface) - Activity ile iletişim için
    public interface NearbyDataListener {
        void onDataReceived(String data);
        void onConnectionStatusChanged(String status);
    }
}