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

        //Read user Id from local storage
        SharedPreferences prefs = getSharedPreferences("AfetLinkPrefs",MODE_PRIVATE);
        long savedUserId = prefs.getLong("CURRENT_USER_ID",-1);

        String userIdString ;
        if (savedUserId != -1){
            userIdString = String.valueOf(savedUserId);
        }else{
            userIdString = "Anonymous";
        }


        //Creting new AidRequest object
        AidRequest newRequest = new AidRequest();
        newRequest.setRequestId(UUID.randomUUID().toString());//unique id for the request
        newRequest.setUserId(userIdString); // Replace with actual user ID !!!!
        newRequest.setTimestamp(System.currentTimeMillis());//current time
        newRequest.setDescription(descriptionText);
        newRequest.setUrgency(urgency);
        newRequest.setLocation(locationCoords);
        newRequest.setAddress(addressText);
        newRequest.setRequestedPackages(selectedPackages);

        // Online moda (Sunucuya) göndermeyi deniyoruz
        ApiClient.getApiService().submitAidRequest(newRequest).enqueue(new Callback<Void>() {
            @Override
            public void onResponse(Call<Void> call, Response<Void> response) {
                if (response.isSuccessful()) {
                    Toast.makeText(RequestAidActivity.this, "Request Received by Center!", Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(RequestAidActivity.this, "Server Error: " + response.code(), Toast.LENGTH_LONG).show();
                    // Sunucu hata verdiyse (Örn: 500) yine de P2P'ye atalım ki umut kesilmesin
                    sendViaP2P(newRequest);
                }
                finish(); // Ekranı işlem TAMAMLANINCA kapat
            }

            @Override
            public void onFailure(Call<Void> call, Throwable t) {
                // İNTERNET YOKSA VEYA BAĞLANTI KOPTUYSA BURASI ÇALIŞIR
                Toast.makeText(RequestAidActivity.this, "Offline Mode: Switching to Mesh Network", Toast.LENGTH_LONG).show();

                // Offline Mod: P2P üzerinden fırlat
                sendViaP2P(newRequest);

                finish(); // Ekranı işlem TAMAMLANINCA kapat
            }
        });
    } // submitRequest() metodu burada biter

    // P2P Gönderimini ayrı bir metoda aldık ki kod temiz kalsın
    // P2P Broadcast AND Save to Local Database (Store and Forward)
    private void sendViaP2P(AidRequest request) {
        try {
            Gson gson = new Gson();
            String jsonPayload = gson.toJson(request);

            // 1. Broadcast to nearby devices via Mesh Network
            NearbyConnectionManager.getInstance(RequestAidActivity.this).sendDataToAll(jsonPayload);
            android.util.Log.d("P2P_SEND", "Payload Broadcasted: " + jsonPayload);

            // 2. Save to our OWN local database so it syncs when we find internet
            databaseExecutor.execute(() -> {
                try {
                    // Map AidRequest to Entity
                    msku.ceng.madlab.testing.localDataBase.AidRequestEntity entity = new msku.ceng.madlab.testing.localDataBase.AidRequestEntity();
                    entity.requestId = request.getRequestId();
                    entity.userId = request.getUserId();
                    entity.timeStamp = request.getTimestamp();
                    entity.description = request.getDescription();
                    entity.urgency = request.getUrgency();
                    entity.location = request.getLocation();
                    entity.address = request.getAddress();
                    entity.requestedPackagesJson = gson.toJson(request.getRequestedPackages());

                    // Save to Room DB
                    msku.ceng.madlab.testing.localDataBase.AppDatabase db = msku.ceng.madlab.testing.localDataBase.AppDatabase.getDatabase(getApplicationContext());
                    db.aidRequestDao().insertRequest(entity);
                    android.util.Log.d("LOCAL_DB", "Saved own request to local database.");

                    // Schedule the WorkManager to sync when internet returns
                    scheduleOfflineDataSync();

                } catch (Exception dbError) {
                    android.util.Log.e("LOCAL_DB", "Error saving own request: " + dbError.getMessage());
                }
            });

        } catch (Exception e) {
            android.util.Log.e("P2P_ERROR", "Error Sending Data: " + e.getMessage());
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