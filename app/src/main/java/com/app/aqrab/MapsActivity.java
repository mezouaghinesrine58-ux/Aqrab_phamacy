package com.app.aqrab;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import org.osmdroid.config.Configuration;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Marker;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MapsActivity extends AppCompatActivity {

    // نموذج بيانات مصغر للصيدلية
    private static class PharmacyItem {
        String id;
        String name;
        String address;
        String phone;
        String photoUrl;
        String description;
        double lat;
        double lon;

        public PharmacyItem(String id, String name, String address, String phone, String photoUrl, String description, double lat, double lon) {
            this.id = id;
            this.name = name;
            this.address = address;
            this.phone = phone;
            this.photoUrl = photoUrl;
            this.description = description;
            this.lat = lat;
            this.lon = lon;
        }
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    // عنصر عرض الخريطة من مكتبة OSMDroid
    private MapView map = null; 
    // مدير الموقع للحصول على إحداثيات GPS
    private LocationManager locationManager; 
    // رمز طلب إذن الموقع
    private static final int REQUEST_LOCATION_PERMISSION = 1; 
    // الدبوس الذي يمثل موقع المستخدم على الخريطة
    private Marker userMarker; 
    // كائن قاعدة بيانات Firestore لجلب مواقع الصيدليات
    private FirebaseFirestore db; 
    // قائمة لحفظ دبابيس (Markers) الصيدليات لعرضها
    private List<Marker> pharmacyMarkers = new ArrayList<>(); 
    // الموقع الحالي للمستخدم
    private Location currentUserLocation;

    // عناصر كارت تفاصيل الصيدلية المنبثق
    private CardView cardPharmacyInfo;
    private TextView tvCardName, tvCardDistance;
    private Button btnCardDirections, btnCardViewProfile;
    private ImageButton btnCloseCard;
    private PharmacyItem selectedPharmacy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // إعدادات مكتبة OSMDroid الضرورية لتحميل الخريطة بشكل صحيح
        Context ctx = getApplicationContext();
        Configuration.getInstance().setUserAgentValue(getPackageName());
        Configuration.getInstance().load(ctx, PreferenceManager.getDefaultSharedPreferences(ctx));

        // تعيين واجهة الخريطة
        setContentView(R.layout.activity_maps);

        // تهيئة Firebase Firestore
        db = FirebaseFirestore.getInstance();

        // تهيئة عنصر الخريطة من الواجهة
        map = findViewById(R.id.mapview);
        map.setTileSource(TileSourceFactory.MAPNIK); // استخدام خرائط Mapnik الافتراضية
        map.setMultiTouchControls(true); // تفعيل اللمس المتعدد (الزووم بالأصابع)
        map.getController().setZoom(12.0); // مستوى التكبير الافتراضي

        // زر العودة للشاشة السابقة
        ImageButton btnBack = findViewById(R.id.btn_back);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        // تهيئة كارت المعلومات السفلية
        cardPharmacyInfo = findViewById(R.id.card_pharmacy_info);
        tvCardName = findViewById(R.id.tv_card_pharmacy_name);
        tvCardDistance = findViewById(R.id.tv_card_pharmacy_distance);
        btnCardDirections = findViewById(R.id.btn_card_directions);
        btnCardViewProfile = findViewById(R.id.btn_card_view_profile);
        btnCloseCard = findViewById(R.id.btn_close_card);

        if (btnCloseCard != null) {
            btnCloseCard.setOnClickListener(v -> {
                if (cardPharmacyInfo != null) cardPharmacyInfo.setVisibility(View.GONE);
            });
        }

        // ضبط هامش الكارت السخلي ليكون مرتفعاً فوق شريط التنقل السفلي للهاتف
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            if (cardPharmacyInfo != null) {
                ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) cardPharmacyInfo.getLayoutParams();
                int margin32dp = (int) (32 * getResources().getDisplayMetrics().density);
                params.bottomMargin = systemBars.bottom + margin32dp;
                cardPharmacyInfo.setLayoutParams(params);
            }
            return insets;
        });

        // التحقق من إذن الموقع وجلب الصيدليات
        checkLocationPermission();
        fetchPharmaciesFromFirestore(); 
    }

    // دالة لجلب مواقع جميع الصيدليات من Firestore وعرضها كدبابيس حمراء
    private void fetchPharmaciesFromFirestore() {
        db.collection("Pharmacies")
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    // مسح الدبابيس القديمة من الخريطة قبل الإضافة الجديدة
                    for (Marker m : pharmacyMarkers) {
                        map.getOverlays().remove(m);
                    }
                    pharmacyMarkers.clear();

                    for (QueryDocumentSnapshot document : queryDocumentSnapshots) {
                        String id = document.getId();
                        String name = document.getString("pharmacyName");
                        String address = document.getString("address");
                        String phone = document.getString("phone");
                        String photoUrl = document.getString("photoUrl");
                        String description = document.getString("description");
                        Double lat = document.getDouble("latitude");
                        Double lon = document.getDouble("longitude");

                        if (lat != null && lon != null) {
                            GeoPoint pharmacyPoint = new GeoPoint(lat, lon);
                            Marker marker = new Marker(map);
                            marker.setPosition(pharmacyPoint);
                            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
                            
                            // تعيين أيقونة الدبوس الأحمر للصيدلية
                            marker.setIcon(ContextCompat.getDrawable(this, R.drawable.ic_red_pin));
                            marker.setTitle(name != null ? name : getString(R.string.role_pharmacy));

                            PharmacyItem item = new PharmacyItem(id, name, address, phone, photoUrl, description, lat, lon);

                            // عند الضغط على الدبوس الأحمر للصيدلية
                            marker.setOnMarkerClickListener((m, mapView) -> {
                                showPharmacyCard(item);
                                return true;
                            });
                            
                            map.getOverlays().add(marker); // إضافة الدبوس للخريطة
                            pharmacyMarkers.add(marker); // حفظه في القائمة
                        }
                    }
                    map.invalidate(); // تحديث عرض الخريطة فوراً
                    if (!pharmacyMarkers.isEmpty()) {
                        Toast.makeText(this, getString(R.string.found_ph_total, pharmacyMarkers.size()), Toast.LENGTH_SHORT).show();
                    }
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(this, "Error loading pharmacies: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    // عرض كارت معلومات الصيدلية والمسافة وأزرار الاتجاهات والبروفايل
    private void showPharmacyCard(PharmacyItem item) {
        if (item == null || cardPharmacyInfo == null) return;
        selectedPharmacy = item;

        tvCardName.setText(item.name != null ? item.name : getString(R.string.role_pharmacy));
        updateDistanceText(item);

        // زر Direction (الاتجاهات)
        btnCardDirections.setOnClickListener(v -> {
            Uri gmmIntentUri = Uri.parse("google.navigation:q=" + item.lat + "," + item.lon);
            Intent mapIntent = new Intent(Intent.ACTION_VIEW, gmmIntentUri);
            mapIntent.setPackage("com.google.android.apps.maps");
            try {
                startActivity(mapIntent);
            } catch (Exception e) {
                Uri webMapUri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + item.lat + "," + item.lon);
                startActivity(new Intent(Intent.ACTION_VIEW, webMapUri));
            }
        });

        // زر رؤية Profile الصيدلية
        btnCardViewProfile.setOnClickListener(v -> {
            float distInKm = getCalculatedDistance(item);
            Intent intent = new Intent(MapsActivity.this, PharmacyDetailActivity.class);
            intent.putExtra("PHARMACY_ID", item.id);
            intent.putExtra("PHARMACY_NAME", item.name);
            intent.putExtra("PHARMACY_ADDRESS", item.address);
            intent.putExtra("PHARMACY_PHOTO", item.photoUrl);
            intent.putExtra("PHARMACY_PHONE", item.phone);
            intent.putExtra("PHARMACY_DESC", item.description);
            intent.putExtra("PHARMACY_LAT", item.lat);
            intent.putExtra("PHARMACY_LON", item.lon);
            intent.putExtra("PHARMACY_DIST", distInKm > 0 ? distInKm : 0f);
            startActivity(intent);
        });

        cardPharmacyInfo.setVisibility(View.VISIBLE);
    }

    // حساب المسافة بالكيلومتر بين موقع المستخدم الحالي والصيدلية
    private float getCalculatedDistance(PharmacyItem item) {
        if (currentUserLocation == null || item == null) return -1f;
        float[] results = new float[1];
        Location.distanceBetween(currentUserLocation.getLatitude(), currentUserLocation.getLongitude(), item.lat, item.lon, results);
        return results[0] / 1000f;
    }

    // تحديث نص المسافة المعروض
    private void updateDistanceText(PharmacyItem item) {
        float distInKm = getCalculatedDistance(item);
        if (distInKm >= 0) {
            tvCardDistance.setText(String.format(Locale.getDefault(), "%.1f km", distInKm));
        } else {
            tvCardDistance.setText("-- km");
        }
    }

    // دالة التحقق من إذن الموقع وطلب الإذن إذا لزم الأمر
    private void checkLocationPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQUEST_LOCATION_PERMISSION);
        } else {
            startLocationUpdates(); // بدء تتبع موقع المستخدم
        }
    }

    // بدء عملية تتبع موقع المستخدم وتحديثه على الخريطة
    private void startLocationUpdates() {
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        try {
            // جلب آخر موقع معروف لسرعة العرض
            Location lastLocation = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (lastLocation == null) lastLocation = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);

            if (lastLocation != null) {
                updateUserLocationOnMap(lastLocation);
            }

            // طلب تحديثات الموقع بشكل مستمر (كل 5 ثواني أو تحرك 5 أمتار)
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000, 5, new LocationListener() {
                @Override
                public void onLocationChanged(@NonNull Location location) {
                    updateUserLocationOnMap(location);
                }
            });
        } catch (SecurityException e) {
            e.printStackTrace();
        }
    }

    // تحديث مكان الدبوس الأخضر الذي يمثل موقع المستخدم الحالي
    private void updateUserLocationOnMap(Location location) {
        this.currentUserLocation = location;
        GeoPoint myPoint = new GeoPoint(location.getLatitude(), location.getLongitude());
        
        if (userMarker == null) {
            userMarker = new Marker(map);
            userMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            // تعيين أيقونة الدبوس الأخضر لموقعك
            userMarker.setIcon(ContextCompat.getDrawable(this, R.drawable.ic_green_pin));
            userMarker.setTitle(getString(R.string.my_position));
            userMarker.setOnMarkerClickListener((m, mapView) -> true);
            map.getOverlays().add(userMarker);
            
            // تمركز الخريطة حول موقع المستخدم عند اكتشافه لأول مرة
            map.getController().animateTo(myPoint);
            map.getController().setZoom(15.0); // تكبير الخريطة لرؤية أفضل للمنطقة المحيطة
        }
        
        userMarker.setPosition(myPoint);
        if (cardPharmacyInfo != null && cardPharmacyInfo.getVisibility() == View.VISIBLE && selectedPharmacy != null) {
            updateDistanceText(selectedPharmacy);
        }
        map.invalidate(); // إعادة رسم الخريطة
    }

    // معالجة استجابة المستخدم لطلب إذن الموقع
    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_LOCATION_PERMISSION) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startLocationUpdates();
            }
        }
    }

    // إدارة دورة حياة الخريطة للحفاظ على الأداء والذاكرة
    @Override
    protected void onResume() { super.onResume(); if (map != null) map.onResume(); }
    @Override
    protected void onPause() { super.onPause(); if (map != null) map.onPause(); }
}
