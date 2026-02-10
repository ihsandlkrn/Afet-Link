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

import msku.ceng.madlab.testing.model.AidRequest;
import msku.ceng.madlab.testing.network.NearbyConnectionManager;
import com.google.android.material.card.MaterialCardView;
import com.google.gson.Gson;

import java.util.HashSet;
import java.util.Set;


public class HomeActivity extends AppCompatActivity {

    private static final int REQUEST_CODE_REQUIRED_PERMISSIONS = 1;

    // NearbyManager referansı
    private NearbyConnectionManager nearbyManager;
    private MaterialCardView btnEmergency;

    //We creat a HashSet.
    private Set<String> processedRequestIds = new HashSet<>();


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
            public void onDataReceived(String data) {
                runOnUiThread(() ->proccesIncomingData(data));
            }

            @Override
            public void onConnectionStatusChanged(String status) {
                runOnUiThread(()->Toast.makeText(HomeActivity.this,"Connections Status: " + status, Toast.LENGTH_SHORT).show());

            }
        });


    }
    //Controls the incoming data
    private void proccesIncomingData(String jsonPayload) {
        try {
            Gson gson = new Gson();
            AidRequest request = gson.fromJson(jsonPayload, AidRequest.class);

            // Checks if the request ID has been processed before
            if (request.getRequestId()==null || processedRequestIds.contains(request.getRequestId())){
                return;
            }

            // new request
            processedRequestIds.add(request.getRequestId());
            showAidDialog(request);

        }catch (Exception e){
            android.util.Log.e("P2P_PARSE", "Error" + e.getMessage());
        }
    }
    // Shows the dialog for the incoming request (Will be deleted later !!!!)
    private void showAidDialog(AidRequest request) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("New Aid Request");
        builder.setMessage(
                "Location: " + request.getLocation() + "\n" +
                        "Emergency Level: " + request.getUrgency() + "\n" +
                        "Needs: " + request.getRequestedPackages() + "\n\n" +
                        "Details: " + request.getDescription()
        );
        builder.setPositiveButton("Okey",null);
        builder.setCancelable(false);
        builder.show();
    }

    /**
     * İzinler verildikten sonra çalışacak asıl kod.
     */
    private void startNearbyOperation() {
        Toast.makeText(this, "Afet Ağına Bağlanılıyor... 📡", Toast.LENGTH_SHORT).show();
        nearbyManager.startAdvertising("Afetzede-Cihaz");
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