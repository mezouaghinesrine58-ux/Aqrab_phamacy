package com.app.aqrab;
import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.DocumentSnapshot;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
public class NearbyPharmaciesActivity extends AppCompatActivity {
    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    // تعريف متغيرات Firestore، الواجهة، والموقع
    private FirebaseFirestore db;
    private LinearLayout llList;
    private TextView tvEmpty;
    private Location userLocation;

    // متغيرات لتخزين بيانات البحث والوصفة الطبية
    private String searchQuery;
    private ArrayList<String> medNames;
    private ArrayList<String> medStrengths;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_nearby_pharmacies);

        // ربط عناصر واجهة المستخدم والحصول على نسخة Firestore
        db = FirebaseFirestore.getInstance();
        llList = findViewById(R.id.ll_pharmacies_list);
        tvEmpty = findViewById(R.id.tv_empty_pharmacies);

        // استقبال بيانات البحث من الـ Intent (سواء بحث نصي أو وصفة)
        searchQuery = getIntent().getStringExtra("SEARCH_QUERY");
        medNames = getIntent().getStringArrayListExtra("MED_NAMES");
        medStrengths = getIntent().getStringArrayListExtra("MED_STRENGTHS");

        // تحديث عنوان الشاشة بناءً على نوع البحث
        TextView tvTitle = findViewById(R.id.tv_title);
        if (searchQuery != null) {
            tvTitle.setText("Results for: " + searchQuery);
        } else if (medNames != null) {
            tvTitle.setText("Prescription Results");
        }

        // العودة عند الضغط على زر الرجوع
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        // جلب موقع المستخدم الحالي لحساب المسافات
        getCurrentLocation();
        
        // توجيه العملية حسب نوع البحث: نصي، وصفة، أو عرض كافة الصيدليات
        if (searchQuery != null) {
            performMedicineSearch(searchQuery);
        } else if (medNames != null) {
            performPrescriptionSearch(medNames, medStrengths);
        } else {
            loadAllPharmacies();
        }
    }

    // إجراء بحث نصي عن دواء معين داخل كافة مخازن الصيدليات
    private void performMedicineSearch(String query) {
        String lowerCaseQuery = query.toLowerCase();
        String capitalized = query.substring(0, 1).toUpperCase() + (query.length() > 1 ? query.substring(1).toLowerCase() : "");

        // البحث عن الدواء بأسماء تبدأ بالحروف المدخلة (صغيرة وكبيرة)
        com.google.android.gms.tasks.Task<com.google.firebase.firestore.QuerySnapshot> t1 = db.collectionGroup("Inventory")
                .whereGreaterThanOrEqualTo("name", lowerCaseQuery)
                .whereLessThanOrEqualTo("name", lowerCaseQuery + "\uf8ff")
                .get();

        com.google.android.gms.tasks.Task<com.google.firebase.firestore.QuerySnapshot> t2 = db.collectionGroup("Inventory")
                .whereGreaterThanOrEqualTo("name", capitalized)
                .whereLessThanOrEqualTo("name", capitalized + "\uf8ff")
                .get();

        // دمج نتائج البحث وجلب بيانات الصيدليات التي يتوفر لديها الدواء
        com.google.android.gms.tasks.Tasks.whenAllSuccess(t1, t2).addOnSuccessListener(results -> {
            java.util.Map<String, Integer> stockMap = new java.util.HashMap<>();
            for (Object res : results) {
                for (QueryDocumentSnapshot doc : (com.google.firebase.firestore.QuerySnapshot) res) {
                    if (doc.getReference().getParent().getParent() != null) {
                        String id = doc.getReference().getParent().getParent().getId();
                        int qty = 0;
                        Object qtyObj = doc.get("quantity");
                        if (qtyObj != null) {
                            try { qty = Integer.parseInt(qtyObj.toString().trim()); } catch (Exception ignored) {}
                        }
                        stockMap.put(id, stockMap.getOrDefault(id, 0) + qty);
                    }
                }
            }
            fetchSpecificPharmaciesWithStock(stockMap);
        });
    }

    private void fetchSpecificPharmaciesWithStock(java.util.Map<String, Integer> stockMap) {
        List<com.google.android.gms.tasks.Task<DocumentSnapshot>> tasks = new ArrayList<>();
        for (String id : stockMap.keySet()) tasks.add(db.collection("Pharmacies").document(id).get());

        com.google.android.gms.tasks.Tasks.whenAllSuccess(tasks).addOnSuccessListener(docs -> {
            List<PharmacyModel> list = new ArrayList<>();
            for (Object obj : docs) {
                DocumentSnapshot doc = (DocumentSnapshot) obj;
                PharmacyModel m = mapDocToPharmacy(doc);
                if (m != null) {
                    Integer qty = stockMap.get(doc.getId());
                    m.availableQuantity = (qty != null) ? qty : 0;
                    list.add(m);
                }
            }
            // الترتيب حسب المسافة
            Collections.sort(list, (p1, p2) -> Float.compare(p1.distance, p2.distance));
            renderList(list);
        });
    }

    // إجراء بحث بناءً على قائمة أدوية في وصفة طبية
    private void performPrescriptionSearch(List<String> names, List<String> strengths) {
        db.collection("Pharmacies").get().addOnSuccessListener(phDocs -> {
            List<com.google.android.gms.tasks.Task<Void>> tasks = new ArrayList<>();
            List<PharmacyModel> results = new ArrayList<>();

            // فحص مخزون كل صيدلية لمطابقته مع الوصفة
            for (QueryDocumentSnapshot ph : phDocs) {
                tasks.add(ph.getReference().collection("Inventory").get().continueWith(task -> {
                    if (!task.isSuccessful()) return null;
                    List<DocumentSnapshot> inventory = task.getResult().getDocuments();
                    int count = 0;
                    for (int i = 0; i < names.size(); i++) {
                        String req = names.get(i);
                        for (DocumentSnapshot item : inventory) {
                            String dbName = item.getString("name");
                            if (dbName != null && isMedicineMatch(req, dbName)) {
                                count++;
                                break;
                            }
                        }
                    }
                    // إذا وجدت تطابقات، أضف الصيدلية إلى النتائج
                    if (count > 0) {
                        PharmacyModel m = mapDocToPharmacy(ph);
                        if (m != null) {
                            m.matchedCount = count;
                            m.totalRequested = names.size();
                            synchronized (results) { results.add(m); }
                        }
                    }
                    return null;
                }));
            }
            // ترتيب النتائج حسب عدد الأدوية المتوفرة ثم المسافة
            com.google.android.gms.tasks.Tasks.whenAllComplete(tasks).addOnSuccessListener(v -> {
                Collections.sort(results, (p1, p2) -> {
                    if (p1.matchedCount != p2.matchedCount) return Integer.compare(p2.matchedCount, p1.matchedCount);
                    return Float.compare(p1.distance, p2.distance);
                });
                renderList(results);
            });
        });
    }

    // تحويل وثيقة Firestore إلى كائن PharmacyModel وحساب المسافة
    private PharmacyModel mapDocToPharmacy(DocumentSnapshot doc) {
        if (!doc.exists()) return null;
        String name = doc.getString("pharmacyName");
        Double lat = doc.getDouble("latitude");
        Double lon = doc.getDouble("longitude");
        double latitude = lat != null ? lat : 0.0;
        double longitude = lon != null ? lon : 0.0;

        float dist = 0;
        if (userLocation != null && lat != null && lon != null) {
            float[] res = new float[1];
            Location.distanceBetween(userLocation.getLatitude(), userLocation.getLongitude(), latitude, longitude, res);
            dist = res[0] / 1000f; // التحويل إلى كيلومتر
        }

        Map<String, Object> hours = (Map<String, Object>) doc.get("workingHours");
        PharmacyStatus status = getPharmacyStatus(this, hours);

        return new PharmacyModel(name, doc.getString("address"), doc.getString("photoUrl"), dist,
                status.isOpen, status.statusText, latitude, longitude,
                doc.getString("phone"), doc.getString("description"), doc.getId());
    }

    // فحص مدى تطابق اسم الدواء المطلوب مع الموجود في قاعدة البيانات (بما في ذلك الأخطاء الإملائية البسيطة)
    private boolean isMedicineMatch(String req, String db) {
        String r = req.toLowerCase().replaceAll("[^a-z0-9]", "");
        String d = db.toLowerCase().replaceAll("[^a-z0-9]", "");
        if (r.isEmpty() || d.isEmpty()) return false;
        if (r.contains(d) || d.contains(r)) return true;
        return getLevenshteinDistance(r, d) <= Math.max(1, Math.min(r.length(), d.length()) / 4);
    }

    // خوارزمية Levenshtein لحساب المسافة بين كلمتين (للمطابقة التقريبية)
    private int getLevenshteinDistance(String s1, String s2) {
        int[] prev = new int[s2.length() + 1];
        for (int j = 0; j <= s2.length(); j++) prev[j] = j;
        for (int i = 1; i <= s1.length(); i++) {
            int[] curr = new int[s2.length() + 1];
            curr[0] = i;
            for (int j = 1; j <= s2.length(); j++) {
                int d = (s1.charAt(i - 1) == s2.charAt(j - 1)) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + d);
            }
            prev = curr;
        }
        return prev[s2.length()];
    }

    // الحصول على إحداثيات موقع المستخدم الحالي (GPS أو Network)
    private void getCurrentLocation() {
        LocationManager locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            try {
                Location loc = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
                if (loc == null) loc = locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
                userLocation = loc;
            } catch (SecurityException e) {
                e.printStackTrace();
            }
        }
    }

    // تحميل كافة الصيدليات من Firestore دون تصفية (الحالة الافتراضية)
    private void loadAllPharmacies() {
        db.collection("Pharmacies")
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    List<PharmacyModel> list = new ArrayList<>();
                    for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                        PharmacyModel m = mapDocToPharmacy(doc);
                        if (m != null) list.add(m);
                    }
                    // الترتيب حسب المسافة
                    Collections.sort(list, (p1, p2) -> Float.compare(p1.distance, p2.distance));
                    renderList(list);
                });
    }

    // عرض قائمة الصيدليات في حاوية الواجهة (LinearLayout) بشكل ديناميكي
    private void renderList(List<PharmacyModel> list) {
        llList.removeAllViews();
        if (list.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            return;
        }
        tvEmpty.setVisibility(View.GONE);

        LayoutInflater inflater = LayoutInflater.from(this);
        for (PharmacyModel pharmacy : list) {
            View itemView = inflater.inflate(R.layout.item_nearby_pharmacy, llList, false);

            TextView tvName = itemView.findViewById(R.id.tv_pharmacy_name);
            TextView tvAddress = itemView.findViewById(R.id.tv_pharmacy_address);
            TextView tvDist = itemView.findViewById(R.id.tv_distance);
            TextView tvStatus = itemView.findViewById(R.id.tv_status);
            ImageView ivPhoto = itemView.findViewById(R.id.iv_pharmacy_img);
            ImageView ivNav = itemView.findViewById(R.id.iv_navigation);

            tvName.setText(pharmacy.name);
            tvAddress.setText(pharmacy.address != null ? pharmacy.address : "Address not available");
            tvDist.setText(String.format(Locale.getDefault(), "%.1f km", pharmacy.distance));

            // عرض حالة التوفر (في حال البحث عن دواء أو وصفة) أو حالة الفتح (مفتوح/مغلق)
            if (pharmacy.availableQuantity >= 0) {
                if (pharmacy.availableQuantity > 0) {
                    tvStatus.setText(getString(R.string.in_stock_qty, pharmacy.availableQuantity));
                    tvStatus.setTextColor(Color.parseColor("#4CAF50"));
                    tvStatus.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#E8F5E9")));
                } else {
                    tvStatus.setText(getString(R.string.out_of_stock));
                    tvStatus.setTextColor(Color.parseColor("#F44336"));
                    tvStatus.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#FFEBEE")));
                }
            } else if (pharmacy.totalRequested > 0) {
                String matchText = getString(R.string.matched) + " " + pharmacy.matchedCount + "/" + pharmacy.totalRequested;
                tvStatus.setText(matchText);
                if (pharmacy.matchedCount == pharmacy.totalRequested) {
                    tvStatus.setTextColor(Color.parseColor("#4CAF50"));
                    tvStatus.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#E8F5E9")));
                } else if (pharmacy.matchedCount >= pharmacy.totalRequested / 2.0) {
                    tvStatus.setTextColor(Color.parseColor("#FFC107"));
                    tvStatus.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#FFF8E1")));
                } else {
                    tvStatus.setTextColor(Color.parseColor("#F44336"));
                    tvStatus.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#FFEBEE")));
                }
            } else {
                tvStatus.setText(pharmacy.statusText);
                if (pharmacy.isOpen) {
                    tvStatus.setTextColor(Color.parseColor("#4CAF50"));
                    tvStatus.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#E8F5E9")));
                } else {
                    tvStatus.setTextColor(Color.parseColor("#F44336"));
                    tvStatus.setBackgroundTintList(ColorStateList.valueOf(Color.parseColor("#FFEBEE")));
                }
            }

            // تحميل صورة الصيدلية
            if (pharmacy.photoUrl != null && !pharmacy.photoUrl.isEmpty()) {
                Glide.with(this).load(pharmacy.photoUrl).placeholder(R.drawable.a_pharmacy).into(ivPhoto);
            } else {
                ivPhoto.setImageResource(R.drawable.a_pharmacy);
            }

            // فتح شاشة تفاصيل الصيدلية عند الضغط على العنصر
            itemView.setOnClickListener(v -> {
                Intent intent = new Intent(this, PharmacyDetailActivity.class);
                intent.putExtra("PHARMACY_ID", pharmacy.id);
                intent.putExtra("PHARMACY_NAME", pharmacy.name);
                intent.putExtra("PHARMACY_ADDRESS", pharmacy.address);
                intent.putExtra("PHARMACY_PHOTO", pharmacy.photoUrl);
                intent.putExtra("PHARMACY_PHONE", pharmacy.phone);
                intent.putExtra("PHARMACY_DESC", pharmacy.description);
                intent.putExtra("PHARMACY_LAT", pharmacy.latitude);
                intent.putExtra("PHARMACY_LON", pharmacy.longitude);
                intent.putExtra("PHARMACY_DIST", pharmacy.distance);
                intent.putExtra("PHARMACY_OPEN", pharmacy.isOpen);
                startActivity(intent);
            });

            // زر الملاحة: فتح خرائط جوجل للوصول للصيدلية
            ivNav.setOnClickListener(v -> {
                Uri gmmIntentUri = Uri.parse("google.navigation:q=" + pharmacy.latitude + "," + pharmacy.longitude);
                Intent mapIntent = new Intent(Intent.ACTION_VIEW, gmmIntentUri);
                mapIntent.setPackage("com.google.android.apps.maps");
                if (mapIntent.resolveActivity(getPackageManager()) != null) {
                    startActivity(mapIntent);
                } else {
                    Uri webMapUri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + pharmacy.latitude + "," + pharmacy.longitude);
                    startActivity(new Intent(Intent.ACTION_VIEW, webMapUri));
                }
            });

            llList.addView(itemView);
        }
    }

    // تحويل الأرقام العربية إلى إنجليزية وتنظيف النص
    private String normalizeDigits(String input) {
        if (input == null) return "";
        StringBuilder sb = new StringBuilder();
        for (char c : input.toCharArray()) {
            if (c >= '٠' && c <= '٩') {
                sb.append((char) ('0' + (c - '٠')));
            } else if (c >= '0' && c <= '9') {
                sb.append(c);
            } else if (c == ':' || c == ' ') {
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }

    public static class PharmacyStatus {
        public boolean isOpen;
        public String statusText;

        public PharmacyStatus(boolean isOpen, String statusText) {
            this.isOpen = isOpen;
            this.statusText = statusText;
        }
    }

    // التحقق من حالة الفتح والإغلاق وساعات العمل
    private PharmacyStatus getPharmacyStatus(Context context, Map<String, Object> hours) {
        if (context == null) {
            return new PharmacyStatus(true, "");
        }
        if (hours == null || hours.isEmpty()) {
            return new PharmacyStatus(true, context.getString(R.string.open_24_7));
        }

        Object open247Obj = hours.get("open247");
        if (open247Obj != null) {
            if (Boolean.TRUE.equals(open247Obj)
                    || "true".equalsIgnoreCase(String.valueOf(open247Obj))
                    || "1".equals(String.valueOf(open247Obj))) {
                return new PharmacyStatus(true, context.getString(R.string.open_24_7));
            }
        }

        Calendar now = Calendar.getInstance();
        int day = now.get(Calendar.DAY_OF_WEEK);
        int currentHour = now.get(Calendar.HOUR_OF_DAY);
        int currentMinute = now.get(Calendar.MINUTE);
        int currentTimeInMinutes = currentHour * 60 + currentMinute;

        String openKey, closeKey;
        switch (day) {
            case Calendar.SATURDAY: openKey = "sat_open"; closeKey = "sat_close"; break;
            case Calendar.SUNDAY: openKey = "sun_open"; closeKey = "sun_close"; break;
            case Calendar.MONDAY: openKey = "mon_open"; closeKey = "mon_close"; break;
            case Calendar.TUESDAY: openKey = "tue_open"; closeKey = "tue_close"; break;
            case Calendar.WEDNESDAY: openKey = "wed_open"; closeKey = "wed_close"; break;
            case Calendar.THURSDAY: openKey = "thu_open"; closeKey = "thu_close"; break;
            case Calendar.FRIDAY: openKey = "fri_open"; closeKey = "fri_close"; break;
            default: openKey = ""; closeKey = ""; break;
        }

        Object openObj = hours.get(openKey);
        Object closeObj = hours.get(closeKey);
        String openTime = openObj != null ? openObj.toString().trim() : "";
        String closeTime = closeObj != null ? closeObj.toString().trim() : "";

        if (openTime.isEmpty() || closeTime.isEmpty()) {
            return new PharmacyStatus(false, context.getString(R.string.closed));
        }

        try {
            int openTotalMinutes = parseTimeToMinutes(openTime);
            int closeTotalMinutes = parseTimeToMinutes(closeTime);
            if (openTotalMinutes < 0 || closeTotalMinutes < 0) {
                return new PharmacyStatus(false, context.getString(R.string.closed));
            }
            if (openTotalMinutes == closeTotalMinutes) {
                return new PharmacyStatus(true, context.getString(R.string.open_24_7));
            }

            if (openTotalMinutes >= 6 * 60 && closeTotalMinutes < openTotalMinutes && closeTotalMinutes + 12 * 60 > openTotalMinutes) {
                closeTotalMinutes += 12 * 60;
            }

            boolean isOpen;
            if (closeTotalMinutes < openTotalMinutes) {
                isOpen = currentTimeInMinutes >= openTotalMinutes || currentTimeInMinutes <= closeTotalMinutes;
            } else {
                isOpen = currentTimeInMinutes >= openTotalMinutes && currentTimeInMinutes <= closeTotalMinutes;
            }

            if (isOpen) {
                String formattedClose = formatTimeForDisplay(closeTime, context);
                return new PharmacyStatus(true, context.getString(R.string.open_until, formattedClose));
            } else {
                return new PharmacyStatus(false, context.getString(R.string.closed));
            }
        } catch (Exception e) {
            return new PharmacyStatus(false, context.getString(R.string.closed));
        }
    }

    // تحويل الوقت إلى إجمالي الدقائق مع دعم كافة التنسيقات والأرقام العربية
    private int parseTimeToMinutes(String time) {
        if (time == null || time.trim().isEmpty()) return -1;
        String clean = normalizeDigits(time).toUpperCase();
        boolean isPM = clean.contains("PM") || clean.contains("م");
        boolean isAM = clean.contains("AM") || clean.contains("ص");
        clean = clean.replaceAll("[^0-9:]", "").trim();
        if (clean.isEmpty()) return -1;

        try {
            int h, m = 0;
            if (clean.contains(":")) {
                String[] parts = clean.split(":");
                if (parts.length == 0) return -1;
                h = Integer.parseInt(parts[0]);
                if (parts.length > 1 && !parts[1].isEmpty()) {
                    m = Integer.parseInt(parts[1]);
                }
            } else {
                h = Integer.parseInt(clean);
            }

            if (isPM && h < 12) h += 12;
            if (isAM && h == 12) h = 0;
            return h * 60 + m;
        } catch (Exception e) {
            return -1;
        }
    }

    private String formatTimeForDisplay(String time, Context context) {
        if (time == null || time.trim().isEmpty()) return "";
        int mins = parseTimeToMinutes(time);
        if (mins < 0) return time;

        int h = mins / 60;
        int m = mins % 60;

        boolean isArabic = false;
        if (context != null) {
            try {
                String lang = context.getResources().getConfiguration().locale.getLanguage();
                if ("ar".equals(lang)) isArabic = true;
            } catch (Exception ignored) {}
        }

        int h12 = h % 12;
        if (h12 == 0) h12 = 12;

        String amPm = (h >= 12) ? (isArabic ? "م" : "PM") : (isArabic ? "ص" : "AM");

        if (m == 0) {
            return String.format(Locale.getDefault(), "%d:00 %s", h12, amPm);
        } else {
            return String.format(Locale.getDefault(), "%d:%02d %s", h12, m, amPm);
        }
    }

    // كلاس داخلي لتمثيل بيانات الصيدلية المستخدمة في القائمة
    private static class PharmacyModel {
        String id, name, address, photoUrl, phone, description;
        float distance;
        boolean isOpen;
        String statusText;
        double latitude, longitude;
        int matchedCount = 0;
        int totalRequested = 0;
        int availableQuantity = -1;

        PharmacyModel(String name, String address, String photoUrl, float distance, boolean isOpen, String statusText, double latitude, double longitude, String phone, String description, String id) {
            this.id = id;
            this.name = name;
            this.address = address;
            this.photoUrl = photoUrl;
            this.distance = distance;
            this.isOpen = isOpen;
            this.statusText = statusText;
            this.latitude = latitude;
            this.longitude = longitude;
            this.phone = phone;
            this.description = description;
        }
    }
}
