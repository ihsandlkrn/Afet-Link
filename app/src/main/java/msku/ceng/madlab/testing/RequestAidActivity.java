package msku.ceng.madlab.testing;

import android.Manifest;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.os.Bundle;
import android.view.View;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import msku.ceng.madlab.testing.model.AidRequest;
import msku.ceng.madlab.testing.network.ApiClient;
import msku.ceng.madlab.testing.network.NearbyConnectionManager;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;


/**
 * Activity responsible for creating Aid Requests.
 * Uses Google Play Services (FusedLocationProviderClient) to fetch GPS coordinates.
 */
public class RequestAidActivity extends AppCompatActivity {

    private MaterialCardView cardFood, cardWarmth, cardHealth, cardHygiene;
    private MaterialButton btnRefreshLocation, btnSubmit;
    private TextView tvLocationCoords, tvAddress;
    private RadioGroup radioGroupUrgency;
    private TextInputEditText etDescription;
    private List<String> selectedPackages = new ArrayList<>();
    // Background thread executor for database operations
    private final java.util.concurrent.ExecutorService databaseExecutor = java.util.concurrent.Executors.newSingleThreadExecutor();


    private FusedLocationProviderClient fusedLocationClient;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_request_aid);


        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);

        initViews();
        setupPackageSelection();

        btnRefreshLocation.setOnClickListener(v -> getRealLocation());
        btnSubmit.setOnClickListener(v -> submitRequest());
    }

    private void getRealLocation() {

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {

            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 100);
            return;
        }

        tvAddress.setText("Getting GPS signal...");


        fusedLocationClient.getLastLocation()
                .addOnSuccessListener(this, new OnSuccessListener<Location>() {
                    @Override
                    public void onSuccess(Location location) {
                        if (location != null) {

                            double lat = location.getLatitude();
                            double lng = location.getLongitude();

                            tvLocationCoords.setText(String.format("%.4f, %.4f", lat, lng));
                            tvAddress.setText("Location Verified via Satellite");
                            Toast.makeText(RequestAidActivity.this, "GPS Location Updated!", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(RequestAidActivity.this, "Could not retrieve location. Try opening Maps.", Toast.LENGTH_LONG).show();
                        }
                    }
                });
    }


    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 100 && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            getRealLocation();
        }
    }


    private void initViews() {

        cardFood = findViewById(R.id.cardFood);
        cardWarmth = findViewById(R.id.cardWarmth);
        cardHealth = findViewById(R.id.cardHealth);
        cardHygiene = findViewById(R.id.cardHygiene);
        btnRefreshLocation = findViewById(R.id.btnRefreshLocation);
        btnSubmit = findViewById(R.id.btnSubmitRequest);
        tvLocationCoords = findViewById(R.id.tvLocationCoords);
        tvAddress = findViewById(R.id.tvAddress);
        radioGroupUrgency = findViewById(R.id.radioGroupUrgency);
        etDescription = findViewById(R.id.etDescription);
    }

    private void setupPackageSelection() {
        View.OnClickListener cardClickListener = view -> {
            MaterialCardView card = (MaterialCardView) view;
            String packageType = "";
            if (card == cardFood) packageType = "Food Pack";
            else if (card == cardWarmth) packageType = "Warmth Pack";
            else if (card == cardHealth) packageType = "Health Pack";
            else if (card == cardHygiene) packageType = "Hygiene Pack";

            if (card.isChecked()) {
                card.setChecked(false);
                selectedPackages.remove(packageType);
                card.setStrokeWidth(0);
            } else {
                card.setChecked(true);
                selectedPackages.add(packageType);
                card.setStrokeWidth(6);
                card.setStrokeColor(getColor(R.color.primary_green));
            }
        };
        cardFood.setOnClickListener(cardClickListener);
        cardWarmth.setOnClickListener(cardClickListener);
        cardHealth.setOnClickListener(cardClickListener);
        cardHygiene.setOnClickListener(cardClickListener);
    }

    private void submitRequest() {
        int selectedId = radioGroupUrgency.getCheckedRadioButtonId();
        String urgency = "Medium";
        if (selectedId == R.id.rbLow) urgency = "Low";
        else if (selectedId == R.id.rbHigh) urgency = "Critical";

        if (selectedPackages.isEmpty()) {
            Toast.makeText(this, "Please select at least one aid package.", Toast.LENGTH_LONG).show();
            return;
        }

        String locationCoords = tvLocationCoords.getText().toString();
        String addressText = tvAddress.getText().toString();
        String descriptionText = etDescription.getText().toString();

        SharedPreferences prefs = getSharedPreferences("AfetLinkPrefs",MODE_PRIVATE);
        long savedUserId = prefs.getLong("CURRENT_USER_ID",-1);
        String userIdString = (savedUserId != -1) ? String.valueOf(savedUserId) : "Anonymous";

        // 1. GERÇEK VERİYİ OLUŞTUR (Açık Veri)
        AidRequest newRequest = new AidRequest();
        newRequest.setRequestId(UUID.randomUUID().toString());
        newRequest.setUserId(userIdString);
        newRequest.setTimestamp(System.currentTimeMillis());
        newRequest.setDescription(descriptionText);
        newRequest.setUrgency(urgency);
        newRequest.setLocation(locationCoords);
        newRequest.setAddress(addressText);
        newRequest.setRequestedPackages(selectedPackages);

        // 2. ENCRYPT AND PLACE IN THE ENVELOPE IMMEDIATELY (Zero-Knowledge Envelope)
        Gson gson = new Gson();
        String rawJsonPayload = gson.toJson(newRequest);
        String encryptedData = msku.ceng.madlab.testing.security.SecurityUtil.encrypt(rawJsonPayload);

        if (encryptedData == null) {
            Toast.makeText(this, "Güvenlik Hatası: Veri şifrelenemedi!", Toast.LENGTH_LONG).show();
            return;
        }

        msku.ceng.madlab.testing.localDataBase.AidRequestEntity envelope = new msku.ceng.madlab.testing.localDataBase.AidRequestEntity();
        envelope.requestId = newRequest.getRequestId();
        envelope.timestamp = newRequest.getTimestamp();
        envelope.encryptedPayload = encryptedData;

        // 3. ONLINE MOD: TRY SENDING THE ENVELOPE DIRECTLY TO THE SERVER.
        ApiClient.getApiService().submitAidRequest(envelope).enqueue(new Callback<Void>() {
            @Override
            public void onResponse(Call<Void> call, Response<Void> response) {
                if (response.isSuccessful()) {
                    Toast.makeText(RequestAidActivity.this, "Request Received securely by Center!", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(RequestAidActivity.this, "Server Error: " + response.code(), Toast.LENGTH_LONG).show();
                    // If there's a server error, still launch to the offline network.
                    sendViaP2P(envelope);
                }
                finish();
            }

            @Override
            public void onFailure(Call<Void> call, Throwable t) {
                // IF THERE IS NO INTERNET ACCESS, REDIRECT TO AN OFFLINE (MESH) NETWORK.
                Toast.makeText(RequestAidActivity.this, "Offline Mode: Switching to Mesh Network", Toast.LENGTH_LONG).show();
                sendViaP2P(envelope);
                finish();
            }
        });
    }

    // P2P Broadcast AND Save to Local Database (Zero-Knowledge Envelope Strategy)
    private void sendViaP2P(msku.ceng.madlab.testing.localDataBase.AidRequestEntity envelope) {
        try {
            Gson gson = new Gson();

            // 1. Convert envelope to JSON (Format that will float in the air)
            String envelopeJson = gson.toJson(envelope);

            // 2. Launch into the Air (Nearby Connections)
            NearbyConnectionManager.getInstance(RequestAidActivity.this).sendDataToAll(envelopeJson);
            android.util.Log.d("P2P_SEND", "Şifreli Zarf (Envelope) Ağa Fırlatıldı!");

            // 3. Save to our local database
            databaseExecutor.execute(() -> {
                try {
                    msku.ceng.madlab.testing.localDataBase.AppDatabase db = msku.ceng.madlab.testing.localDataBase.AppDatabase.getDatabase(getApplicationContext());
                    db.aidRequestDao().insertRequest(envelope);
                    android.util.Log.d("LOCAL_DB", "Kendi şifreli zarfımız yerel veritabanına kaydedildi.");

                    // Trigger SyncWorker to launch the code to the backend when the internet connection is restored.
                    scheduleOfflineDataSync();

                } catch (Exception dbError) {
                    android.util.Log.e("LOCAL_DB", "Zarf kaydedilirken hata: " + dbError.getMessage());
                }
            });

        } catch (Exception e) {
            android.util.Log.e("P2P_ERROR", "Veri Gönderim Hatası: " + e.getMessage());
        }
    }

    /**
     * Schedules a background worker to sync local database records to the server.
     */
    private void scheduleOfflineDataSync() {
        androidx.work.Constraints constraints = new androidx.work.Constraints.Builder()
                .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                .build();

        androidx.work.OneTimeWorkRequest syncRequest = new androidx.work.OneTimeWorkRequest.Builder(msku.ceng.madlab.testing.sync.SyncWorker.class)
                .setConstraints(constraints)
                .build();

        androidx.work.WorkManager.getInstance(getApplicationContext()).enqueueUniqueWork(
                "OfflineDataSync",
                androidx.work.ExistingWorkPolicy.REPLACE,
                syncRequest
        );
        android.util.Log.d("SYNC_MANAGER", "Sync job scheduled from RequestAidActivity.");
    }
}