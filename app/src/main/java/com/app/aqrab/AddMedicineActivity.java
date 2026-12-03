package com.app.aqrab;

import android.app.DatePickerDialog;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;

public class AddMedicineActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    // حقول إدخال بيانات الدواء
    private EditText etName, etBrand, etStrength, etQuantity, etPurchasePrice, etSellingPrice, etBatch, etManufactureDate, etExpiryDate;
    // قوائم الاختيار (الفئة، الشكل الدوائي، الوحدة، وقت التنبيه)
    private Spinner spinnerCategory, spinnerForm, spinnerUnit, spinnerAlert;
    // زر الحفظ والعنوان
    private Button btnSave;
    private TextView tvTitle;
    // كائنات Firebase
    private FirebaseFirestore db;
    private FirebaseAuth mAuth;

    // متغيّرات وضع التعديل
    private boolean isEditMode = false;
    private String editMedicineId;
    private String editPharmacyId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_add_medicine);

        // تهيئة Firebase
        db = FirebaseFirestore.getInstance();
        mAuth = FirebaseAuth.getInstance();

        // فحص وضع التعديل من الـ Intent
        isEditMode = getIntent().getBooleanExtra("is_edit_mode", false);
        editMedicineId = getIntent().getStringExtra("medicine_id");
        editPharmacyId = getIntent().getStringExtra("pharmacy_id");

        // تهيئة العناصر والوظائف
        initViews();
        setupSpinners();
        setupDatePickers();

        if (isEditMode) {
            if (tvTitle != null) {
                tvTitle.setText(R.string.edit);
            }
            btnSave.setText(R.string.edit);
            populateEditFields();
        }

        // تفعيل زر الحفظ / التحديث
        btnSave.setOnClickListener(v -> saveMedicine());
        
        // زر العودة
        ImageButton btnBack = findViewById(R.id.btn_back);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }
    }

    // ربط عناصر XML بالكود
    private void initViews() {
        tvTitle = findViewById(R.id.tv_title_add_medicine);
        etName = findViewById(R.id.et_medicine_name);
        etBrand = findViewById(R.id.et_brand);
        etStrength = findViewById(R.id.et_strength);
        etQuantity = findViewById(R.id.et_quantity);
        etPurchasePrice = findViewById(R.id.et_purchase_price);
        etSellingPrice = findViewById(R.id.et_selling_price);
        etBatch = findViewById(R.id.et_batch_number);
        etManufactureDate = findViewById(R.id.et_manufacture_date);
        etExpiryDate = findViewById(R.id.et_expiry_date);
        
        spinnerCategory = findViewById(R.id.spinner_category);
        spinnerForm = findViewById(R.id.spinner_form);
        spinnerUnit = findViewById(R.id.spinner_unit);
        spinnerAlert = findViewById(R.id.spinner_alert);
        
        btnSave = findViewById(R.id.btn_save_medicine);
    }

    private void populateEditFields() {
        String name = getIntent().getStringExtra("name");
        String brand = getIntent().getStringExtra("brand");
        String category = getIntent().getStringExtra("category");
        String strength = getIntent().getStringExtra("strength");
        String form = getIntent().getStringExtra("form");
        String quantity = getIntent().getStringExtra("quantity");
        String unit = getIntent().getStringExtra("unit");
        String purchasePrice = getIntent().getStringExtra("purchasePrice");
        String sellingPrice = getIntent().getStringExtra("sellingPrice");
        String batch = getIntent().getStringExtra("batchNumber");
        String manufactureDate = getIntent().getStringExtra("manufactureDate");
        String expiryDate = getIntent().getStringExtra("expiryDate");
        String alertBefore = getIntent().getStringExtra("alertBefore");

        if (name != null) etName.setText(name);
        if (brand != null) etBrand.setText(brand);
        if (strength != null) etStrength.setText(strength);
        if (quantity != null) etQuantity.setText(quantity);
        if (purchasePrice != null) etPurchasePrice.setText(purchasePrice);
        if (sellingPrice != null) etSellingPrice.setText(sellingPrice);
        if (batch != null) etBatch.setText(batch);
        if (manufactureDate != null) etManufactureDate.setText(manufactureDate);
        if (expiryDate != null) etExpiryDate.setText(expiryDate);

        setSpinnerSelection(spinnerCategory, category);
        setSpinnerSelection(spinnerForm, form);
        setSpinnerSelection(spinnerUnit, unit);
        setSpinnerSelection(spinnerAlert, alertBefore);
    }

    private void setSpinnerSelection(Spinner spinner, String value) {
        if (spinner != null && value != null && spinner.getAdapter() != null) {
            ArrayAdapter<?> adapter = (ArrayAdapter<?>) spinner.getAdapter();
            for (int i = 0; i < adapter.getCount(); i++) {
                Object item = adapter.getItem(i);
                if (item != null && value.equalsIgnoreCase(item.toString())) {
                    spinner.setSelection(i);
                    break;
                }
            }
        }
    }

    // إعداد مستمعي حقول التاريخ لفتح نافذة التقويم
    private void setupDatePickers() {
        etManufactureDate.setOnClickListener(v -> showDatePicker(etManufactureDate));
        etExpiryDate.setOnClickListener(v -> showDatePicker(etExpiryDate));
    }

    // دالة إظهار نافذة اختيار التاريخ
    private void showDatePicker(EditText editText) {
        Calendar calendar = Calendar.getInstance();
        int year = calendar.get(Calendar.YEAR);
        int month = calendar.get(Calendar.MONTH);
        int day = calendar.get(Calendar.DAY_OF_MONTH);

        DatePickerDialog datePickerDialog = new DatePickerDialog(this, (view, year1, month1, dayOfMonth) -> {
            String date = dayOfMonth + "/" + (month1 + 1) + "/" + year1;
            editText.setText(date);
        }, year, month, day);
        datePickerDialog.show();
    }

    // دالة حفظ/تحديث بيانات الدواء في قاعدة البيانات
    private void saveMedicine() {
        // جلب البيانات من الحقول
        String name = etName.getText().toString().trim();
        String brand = etBrand.getText().toString().trim();
        String strength = etStrength.getText().toString().trim();
        String quantity = etQuantity.getText().toString().trim();
        String purchasePrice = etPurchasePrice.getText().toString().trim();
        String sellingPrice = etSellingPrice.getText().toString().trim();
        String batch = etBatch.getText().toString().trim();
        String manufactureDate = etManufactureDate.getText().toString().trim();
        String expiryDate = etExpiryDate.getText().toString().trim();

        // التحقق من الحقول الإلزامية
        if (TextUtils.isEmpty(name)) {
            etName.setError("Required");
            return;
        }
        if (TextUtils.isEmpty(quantity)) {
            etQuantity.setError("Required");
            return;
        }
        if (TextUtils.isEmpty(expiryDate)) {
            etExpiryDate.setError("Required");
            return;
        }

        // التأكد من وجود مستخدم مسجل
        if (mAuth.getCurrentUser() == null) {
            Toast.makeText(this, "Please login first", Toast.LENGTH_SHORT).show();
            return;
        }

        String userId = mAuth.getCurrentUser().getUid();

        // تحضير خريطة البيانات (Map) للحفظ
        Map<String, Object> medicine = new HashMap<>();
        medicine.put("name", name);
        medicine.put("brand", brand);
        medicine.put("category", spinnerCategory.getSelectedItem().toString());
        medicine.put("strength", strength);
        medicine.put("form", spinnerForm.getSelectedItem().toString());
        medicine.put("quantity", quantity);
        medicine.put("unit", spinnerUnit.getSelectedItem().toString());
        medicine.put("purchasePrice", purchasePrice);
        medicine.put("sellingPrice", sellingPrice);
        medicine.put("batchNumber", batch);
        medicine.put("manufactureDate", manufactureDate);
        medicine.put("expiryDate", expiryDate);
        medicine.put("alertBefore", spinnerAlert.getSelectedItem().toString());
        medicine.put("ownerId", userId);

        if (isEditMode) {
            btnSave.setEnabled(false);
            btnSave.setText("Updating...");

            if (editPharmacyId != null && !editPharmacyId.isEmpty()) {
                updateMedicineInFirestore(editPharmacyId, editMedicineId, medicine);
            } else {
                findPharmacyDoc(userId, (pharmacyDocId, pharmacyName) -> {
                    if (pharmacyDocId != null) {
                        updateMedicineInFirestore(pharmacyDocId, editMedicineId, medicine);
                    } else {
                        btnSave.setEnabled(true);
                        btnSave.setText(R.string.edit);
                        Toast.makeText(this, "No matching Pharmacy found.", Toast.LENGTH_LONG).show();
                    }
                });
            }
            return;
        }

        medicine.put("createdAt", System.currentTimeMillis());

        btnSave.setEnabled(false); // تعطيل الزر لمنع الإضافة المتكررة
        btnSave.setText("Checking Access...");

        findPharmacyDoc(userId, (pharmacyDocId, pharmacyName) -> {
            if (pharmacyDocId != null) {
                db.collection("Pharmacies").document(pharmacyDocId)
                        .collection("Inventory")
                        .add(medicine)
                        .addOnSuccessListener(documentReference -> {
                            checkPendingRequests(name, pharmacyName, pharmacyDocId);
                            Toast.makeText(AddMedicineActivity.this, "Successfully added to " + pharmacyName, Toast.LENGTH_LONG).show();
                            finish();
                        })
                        .addOnFailureListener(e -> {
                            btnSave.setEnabled(true);
                            btnSave.setText("Save Medicine");
                            Toast.makeText(this, "Failed to save: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        });
            } else {
                btnSave.setEnabled(true);
                btnSave.setText("Save Medicine");
                Toast.makeText(this, "No matching Pharmacy found.", Toast.LENGTH_LONG).show();
            }
        });
    }

    private interface OnPharmacyFound {
        void onFound(String pharmacyDocId, String pharmacyName);
    }

    private void findPharmacyDoc(String userId, OnPharmacyFound listener) {
        db.collection("Pharmacies").document(userId).get().addOnSuccessListener(doc -> {
            if (doc.exists()) {
                String pName = doc.getString("pharmacyName");
                if (TextUtils.isEmpty(pName)) pName = doc.getString("fullName");
                if (TextUtils.isEmpty(pName)) pName = "Pharmacy";
                if (doc.getString("ownerId") == null) {
                    db.collection("Pharmacies").document(userId).update("ownerId", userId, "role", "Pharmacy");
                }
                listener.onFound(userId, pName);
            } else {
                db.collection("Pharmacies")
                        .whereEqualTo("ownerId", userId)
                        .limit(1)
                        .get()
                        .addOnSuccessListener(queryDocumentSnapshots -> {
                            if (!queryDocumentSnapshots.isEmpty()) {
                                com.google.firebase.firestore.DocumentSnapshot pDoc = queryDocumentSnapshots.getDocuments().get(0);
                                String pharmacyDocId = pDoc.getId();
                                String pharmacyName = pDoc.getString("pharmacyName");
                                if (TextUtils.isEmpty(pharmacyName)) pharmacyName = pDoc.getString("fullName");
                                if (TextUtils.isEmpty(pharmacyName)) pharmacyName = "Pharmacy";
                                listener.onFound(pharmacyDocId, pharmacyName);
                            } else {
                                String userEmail = mAuth.getCurrentUser() != null ? mAuth.getCurrentUser().getEmail() : null;
                                if (userEmail != null && !userEmail.isEmpty()) {
                                    db.collection("Pharmacies").whereEqualTo("email", userEmail).limit(1).get().addOnSuccessListener(queryE -> {
                                        if (!queryE.isEmpty()) {
                                            com.google.firebase.firestore.DocumentSnapshot eDoc = queryE.getDocuments().get(0);
                                            String pharmacyDocId = eDoc.getId();
                                            String pharmacyName = eDoc.getString("pharmacyName");
                                            if (TextUtils.isEmpty(pharmacyName)) pharmacyName = eDoc.getString("fullName");
                                            if (TextUtils.isEmpty(pharmacyName)) pharmacyName = "Pharmacy";
                                            eDoc.getReference().update("ownerId", userId, "role", "Pharmacy");
                                            listener.onFound(pharmacyDocId, pharmacyName);
                                        } else {
                                            listener.onFound(null, null);
                                        }
                                    }).addOnFailureListener(e -> listener.onFound(null, null));
                                } else {
                                    listener.onFound(null, null);
                                }
                            }
                        })
                        .addOnFailureListener(e -> listener.onFound(null, null));
            }
        }).addOnFailureListener(e -> listener.onFound(null, null));
    }

    private void updateMedicineInFirestore(String phId, String medId, Map<String, Object> medicine) {
        db.collection("Pharmacies").document(phId)
                .collection("Inventory").document(medId)
                .set(medicine, SetOptions.merge())
                .addOnSuccessListener(aVoid -> {
                    Toast.makeText(AddMedicineActivity.this, "Medicine updated successfully", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .addOnFailureListener(e -> {
                    btnSave.setEnabled(true);
                    btnSave.setText(R.string.edit);
                    Toast.makeText(AddMedicineActivity.this, "Failed to update: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
    }

    // إعداد البيانات والقوائم المنسدلة (Spinners)
    private void setupSpinners() {
        String[] categories = {"Antibiotics", "Painkillers", "Vitamins", "Diabetes", "Hypertension", "Other"};
        setupSpinnerAdapter(spinnerCategory, categories);

        String[] forms = {"Tablet", "Capsule", "Syrup", "Injection", "Ointment", "Drops"};
        setupSpinnerAdapter(spinnerForm, forms);

        String[] units = {"Box", "Strip", "Bottle", "Piece"};
        setupSpinnerAdapter(spinnerUnit, units);

        String[] alerts = {"No Alert", "1 Week Before", "1 Month Before", "3 Months Before"};
        setupSpinnerAdapter(spinnerAlert, alerts);
    }

    // دالة مساعدة لربط مصفوفة نصوص بـ Spinner
    private void setupSpinnerAdapter(Spinner spinner, String[] data) {
        if (spinner != null) {
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, data);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spinner.setAdapter(adapter);
        }
    }

    // التحقق من وجود طلبات مسبقة لهذا الدواء من قبل المرضى
    private void checkPendingRequests(String medicineName, String pharmacyName, String pharmacyId) {
        db.collection("MedicineRequests")
                .whereEqualTo("medicineName", medicineName.toLowerCase())
                .whereEqualTo("status", "pending")
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    if (!queryDocumentSnapshots.isEmpty()) {
                        for (com.google.firebase.firestore.QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                            String patientId = doc.getString("patientId");
                            if (patientId != null) {
                                sendNotificationToPatient(patientId, medicineName, pharmacyName, pharmacyId, doc.getId());
                            }
                        }
                        Toast.makeText(this, "Notification sent to " + queryDocumentSnapshots.size() + " patients!", Toast.LENGTH_SHORT).show();
                    }
                })
                .addOnFailureListener(e -> {
                    android.util.Log.e("Firestore", "Error checking requests: " + e.getMessage());
                });
    }

    // "إرسال" إشعار للمريض (بإضافته لمجموعة الإشعارات في قاعدة البيانات)
    private void sendNotificationToPatient(String patientId, String medName, String phName, String phId, String requestId) {
        Map<String, Object> notification = new HashMap<>();
        notification.put("userId", patientId);
        notification.put("title", "Medicine Available! 💊");
        notification.put("message", "The medicine '" + medName + "' you requested is now available at '" + phName + "'.");
        notification.put("pharmacyId", phId);
        notification.put("timestamp", System.currentTimeMillis());
        notification.put("isRead", false);
        notification.put("type", "request_fulfilled");

        // حفظ الإشعار في مجموعة Notifications ليراه المستخدم عند فتح التطبيق
        db.collection("Notifications").add(notification);

        // تحديث حالة الطلب ليصبح مكتمل
        db.collection("MedicineRequests").document(requestId)
                .update("status", "fulfilled");
    }
}
