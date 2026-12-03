package com.app.aqrab;

import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

public class ProfileActivity extends AppCompatActivity {
    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    // تعريف متغيرات واجهة المستخدم (حقول الإدخال، الأزرار، والصورة)
    private EditText etPharmacyName, etOwnerName, etEmail, etPhone, etAddress, etDescription;
    private ImageView ivPharmacyPhoto;
    private Button btnSave;
    private ImageButton btnBack;

    // تعريف متغيرات Firebase لقاعدة البيانات والمصادقة
    private FirebaseFirestore db;
    private FirebaseAuth mAuth;
    private String pharmacyDocId; // لتخزين معرف وثيقة الصيدلية في Firestore

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);

        getWindow().setStatusBarColor(android.graphics.Color.TRANSPARENT);
        androidx.core.view.WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(false);

        android.view.View mainView = findViewById(R.id.main_profile);
        android.view.View toolbar = findViewById(R.id.ll_toolbar);
        if (mainView != null) {
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(mainView, (v, insets) -> {
                androidx.core.graphics.Insets systemBars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom);
                if (toolbar != null) {
                    toolbar.setPadding(toolbar.getPaddingLeft(), systemBars.top, toolbar.getPaddingRight(), toolbar.getPaddingBottom());
                }
                return insets;
            });
        }

        // الحصول على مثيلات خدمات Firebase
        db = FirebaseFirestore.getInstance();
        mAuth = FirebaseAuth.getInstance();

        // ربط العناصر وتحميل البيانات الحالية
        initViews();
        loadProfileData();

        // إغلاق النشاط عند الضغط على زر الرجوع
        btnBack.setOnClickListener(v -> finish());

        // تنفيذ عملية الحفظ عند الضغط على زر "حفظ"
        btnSave.setOnClickListener(v -> saveProfileData());
    }

    // ربط عناصر واجهة المستخدم بمتغيرات الكود وتعريف القيم الأولية
    private void initViews() {
        btnBack = findViewById(R.id.btn_back);
        btnSave = findViewById(R.id.btn_save_profile);
        ivPharmacyPhoto = findViewById(R.id.iv_profile_pharmacy);

        etPharmacyName = findViewById(R.id.et_profile_pharmacy_name);
        etOwnerName = findViewById(R.id.et_profile_owner_name);
        etEmail = findViewById(R.id.et_profile_email);
        etPhone = findViewById(R.id.et_profile_phone);
        etAddress = findViewById(R.id.et_profile_address);
        etDescription = findViewById(R.id.et_profile_description);

        // عرض بريد المستخدم الحالي إذا كان متاحاً
        if (mAuth.getCurrentUser() != null) {
            etEmail.setText(mAuth.getCurrentUser().getEmail());
        }
    }

    // جلب بيانات الملف الشخصي للصيدلية من Firestore بناءً على معرف المستخدم الحالي
    private void loadProfileData() {
        if (mAuth.getCurrentUser() == null) return;
        String userId = mAuth.getCurrentUser().getUid();
        String userEmail = mAuth.getCurrentUser().getEmail();

        db.collection("Pharmacies").document(userId).get().addOnSuccessListener(doc -> {
            if (doc.exists()) {
                pharmacyDocId = userId;
                if (doc.getString("ownerId") == null) {
                    db.collection("Pharmacies").document(userId).update("ownerId", userId, "role", "Pharmacy");
                }
                populateProfileData(doc.getData());
            } else {
                db.collection("Pharmacies")
                        .whereEqualTo("ownerId", userId)
                        .get()
                        .addOnSuccessListener(queryDocumentSnapshots -> {
                            if (!queryDocumentSnapshots.isEmpty()) {
                                pharmacyDocId = queryDocumentSnapshots.getDocuments().get(0).getId();
                                populateProfileData(queryDocumentSnapshots.getDocuments().get(0).getData());
                            } else if (userEmail != null && !userEmail.isEmpty()) {
                                db.collection("Pharmacies").whereEqualTo("email", userEmail).get().addOnSuccessListener(queryE -> {
                                    if (!queryE.isEmpty()) {
                                        com.google.firebase.firestore.DocumentSnapshot eDoc = queryE.getDocuments().get(0);
                                        pharmacyDocId = eDoc.getId();
                                        eDoc.getReference().update("ownerId", userId, "role", "Pharmacy");
                                        populateProfileData(eDoc.getData());
                                    }
                                });
                            }
                        });
            }
        });
    }

    private void populateProfileData(Map<String, Object> data) {
        if (data != null) {
            String pName = (String) data.get("pharmacyName");
            if (pName == null || pName.isEmpty()) pName = (String) data.get("fullName");
            etPharmacyName.setText(pName);
            etOwnerName.setText((String) data.get("ownerName"));
            etPhone.setText((String) data.get("phone"));
            etAddress.setText((String) data.get("address"));
            etDescription.setText((String) data.get("description"));

            String photoUrl = (String) data.get("photoUrl");
            if (photoUrl != null && !photoUrl.isEmpty()) {
                Glide.with(this).load(photoUrl).circleCrop().into(ivPharmacyPhoto);
            }
        }
    }

    // حفظ أو تحديث بيانات الملف الشخصي في Firestore
    private void saveProfileData() {
        String name = etPharmacyName.getText().toString().trim();
        String owner = etOwnerName.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        String address = etAddress.getText().toString().trim();
        String description = etDescription.getText().toString().trim();

        // التحقق من إدخال اسم الصيدلية كشرط أساسي
        if (TextUtils.isEmpty(name)) {
            etPharmacyName.setError("Required");
            btnSave.setEnabled(true);
            btnSave.setText("Update Profile");
            return;
        }

        // تحضير الخريطة (Map) بالبيانات المراد تحديثها
        Map<String, Object> updates = new HashMap<>();
        updates.put("pharmacyName", name);
        updates.put("fullName", name);
        updates.put("ownerName", owner);
        updates.put("phone", phone);
        updates.put("address", address);
        updates.put("description", description);

        String userId = mAuth.getCurrentUser() != null ? mAuth.getCurrentUser().getUid() : null;
        if (userId != null) {
            updates.put("ownerId", userId);
            updates.put("role", "Pharmacy");
            getSharedPreferences("AqrabPrefs", MODE_PRIVATE).edit()
                    .putString("pharmacy_name", name)
                    .putString("user_name", name)
                    .apply();
        }
        if (pharmacyDocId == null && userId != null) {
            pharmacyDocId = userId;
        }

        if (pharmacyDocId != null) {
            // تحديث الوثيقة الموجودة مسبقاً أو إنشاؤها إذا لم تكن موجودة
            db.collection("Pharmacies").document(pharmacyDocId)
                    .set(updates, com.google.firebase.firestore.SetOptions.merge())
                    .addOnSuccessListener(aVoid -> {
                        Toast.makeText(this, "Profile updated successfully", Toast.LENGTH_SHORT).show();
                        finish();
                    })
                    .addOnFailureListener(e -> {
                        btnSave.setEnabled(true);
                        btnSave.setText("Update Profile");
                        Toast.makeText(this, "Update failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    });
        }
    }
}