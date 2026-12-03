package com.app.aqrab;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(Context newBase) {
        // تطبيق اللغة المختارة عند بدء النشاط
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onStart() {
        super.onStart();
        // الحصول على المستخدم الحالي من Firebase
        FirebaseUser currentUser = FirebaseAuth.getInstance().getCurrentUser();
        // إذا كان المستخدم مسجلاً دخوله مسبقاً
        if (currentUser != null) {
            String uid = currentUser.getUid();
            android.content.SharedPreferences prefs = getSharedPreferences("AqrabPrefs", MODE_PRIVATE);
            String savedRole = prefs.getString("user_role", "");

            // إذا كان محفوظ محلياً كصيدلية بشكل مؤكد، ننتقل فوراً لسرعة الاستجابة
            if ("Pharmacy".equals(savedRole)) {
                String pName = prefs.getString("pharmacy_name", prefs.getString("user_name", ""));
                Intent intent = new Intent(MainActivity.this, PharmacyActivity.class);
                if (!pName.isEmpty()) {
                    intent.putExtra("PHARMACY_NAME", pName);
                }
                startActivity(intent);
                finish();
                return;
            }

            // التحقق من قاعدة بيانات Firestore (البحث أولاً في Pharmacies لمنع أي توجيه خاطئ)
            FirebaseFirestore db = FirebaseFirestore.getInstance();
            String userEmail = currentUser.getEmail() != null ? currentUser.getEmail() : "";

            db.collection("Pharmacies").document(uid).get().addOnSuccessListener(docP -> {
                if (docP.exists()) {
                    navigateToPharmacy(prefs, docP, uid);
                } else {
                    db.collection("Pharmacies").whereEqualTo("ownerId", uid).get().addOnSuccessListener(queryP -> {
                        if (!queryP.isEmpty()) {
                            navigateToPharmacy(prefs, queryP.getDocuments().get(0), uid);
                        } else {
                            if (!android.text.TextUtils.isEmpty(userEmail)) {
                                db.collection("Pharmacies").whereEqualTo("email", userEmail).get().addOnSuccessListener(queryE -> {
                                    if (!queryE.isEmpty()) {
                                        com.google.firebase.firestore.DocumentSnapshot eDoc = queryE.getDocuments().get(0);
                                        eDoc.getReference().update("ownerId", uid, "role", "Pharmacy");
                                        navigateToPharmacy(prefs, eDoc, uid);
                                    } else {
                                        checkUsersCollection(db, prefs, uid, currentUser);
                                    }
                                }).addOnFailureListener(e -> checkUsersCollection(db, prefs, uid, currentUser));
                            } else {
                                checkUsersCollection(db, prefs, uid, currentUser);
                            }
                        }
                    }).addOnFailureListener(e -> checkUsersCollection(db, prefs, uid, currentUser));
                }
            }).addOnFailureListener(e -> checkUsersCollection(db, prefs, uid, currentUser));
        }
    }

    private void navigateToPharmacy(android.content.SharedPreferences prefs, com.google.firebase.firestore.DocumentSnapshot docP, String uid) {
        String pName = docP.getString("pharmacyName");
        if (android.text.TextUtils.isEmpty(pName)) pName = docP.getString("fullName");
        if (android.text.TextUtils.isEmpty(pName)) pName = "Pharmacy";

        if (docP.getString("ownerId") == null) {
            docP.getReference().update("ownerId", uid, "role", "Pharmacy");
        }

        prefs.edit()
                .putString("user_role", "Pharmacy")
                .putString("user_name", pName)
                .putString("pharmacy_name", pName)
                .apply();

        Intent intent = new Intent(MainActivity.this, PharmacyActivity.class);
        intent.putExtra("PHARMACY_NAME", pName);
        startActivity(intent);
        finish();
    }

    private void checkUsersCollection(FirebaseFirestore db, android.content.SharedPreferences prefs, String uid, FirebaseUser currentUser) {
        db.collection("Users").document(uid).get().addOnSuccessListener(doc -> {
            if (doc.exists()) {
                String role = doc.getString("role");
                if ("Pharmacy".equalsIgnoreCase(role)) {
                    String pName = doc.getString("pharmacyName");
                    if (android.text.TextUtils.isEmpty(pName)) pName = doc.getString("fullName");
                    if (android.text.TextUtils.isEmpty(pName)) pName = "Pharmacy";

                    prefs.edit()
                            .putString("user_role", "Pharmacy")
                            .putString("user_name", pName)
                            .putString("pharmacy_name", pName)
                            .apply();

                    Intent intent = new Intent(MainActivity.this, PharmacyActivity.class);
                    intent.putExtra("PHARMACY_NAME", pName);
                    startActivity(intent);
                    finish();
                } else {
                    String name = doc.getString("fullName");
                    prefs.edit()
                            .putString("user_role", "Patient")
                            .putString("user_name", name)
                            .apply();

                    Intent intent = new Intent(MainActivity.this, PatientActivity.class);
                    intent.putExtra("user_name", name);
                    startActivity(intent);
                    finish();
                }
            } else {
                showRoleSelectionDialog(currentUser);
            }
        }).addOnFailureListener(e -> showRoleSelectionDialog(currentUser));
    }

    private void showRoleSelectionDialog(FirebaseUser currentUser) {
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_select_role, null);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setView(dialogView)
                .setCancelable(false)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
        }

        View btnPatient = dialogView.findViewById(R.id.btn_dialog_patient);
        View btnPharmacy = dialogView.findViewById(R.id.btn_dialog_pharmacy);

        String uid = currentUser.getUid();
        String name = currentUser.getDisplayName() != null ? currentUser.getDisplayName() : "User";
        String email = currentUser.getEmail() != null ? currentUser.getEmail() : "";

        btnPatient.setOnClickListener(v -> {
            dialog.dismiss();
            Map<String, Object> userData = new HashMap<>();
            userData.put("fullName", name);
            userData.put("email", email);
            userData.put("role", "Patient");
            userData.put("createdAt", System.currentTimeMillis());

            FirebaseFirestore.getInstance().collection("Users").document(uid).set(userData)
                    .addOnSuccessListener(aVoid -> {
                        getSharedPreferences("AqrabPrefs", MODE_PRIVATE).edit()
                                .putString("user_role", "Patient")
                                .putString("user_name", name)
                                .apply();
                        Intent intent = new Intent(MainActivity.this, PatientActivity.class);
                        intent.putExtra("user_name", name);
                        startActivity(intent);
                        finish();
                    });
        });

        btnPharmacy.setOnClickListener(v -> {
            dialog.dismiss();
            Map<String, Object> userData = new HashMap<>();
            userData.put("pharmacyName", name);
            userData.put("fullName", name);
            userData.put("ownerId", uid);
            userData.put("email", email);
            userData.put("role", "Pharmacy");
            userData.put("createdAt", System.currentTimeMillis());

            FirebaseFirestore.getInstance().collection("Pharmacies").document(uid).set(userData)
                    .addOnSuccessListener(aVoid -> {
                        FirebaseFirestore.getInstance().collection("Users").document(uid).set(userData);
                        getSharedPreferences("AqrabPrefs", MODE_PRIVATE).edit()
                                .putString("user_role", "Pharmacy")
                                .putString("user_name", name)
                                .putString("pharmacy_name", name)
                                .apply();
                        Intent intent = new Intent(MainActivity.this, PharmacyActivity.class);
                        intent.putExtra("PHARMACY_NAME", name);
                        startActivity(intent);
                        finish();
                    });
        });

        dialog.show();
    }

    @SuppressLint("MissingInflatedId")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // تفعيل ميزة العرض من الحافة إلى الحافة
        EdgeToEdge.enable(this);
        // تحديد واجهة النشاط
        setContentView(R.layout.activity_main);

        // إعداد هوامش النظام لتجنب التداخل مع أزرار التنقل أو النوتش
        if (findViewById(R.id.main) != null) {
            ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
                Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
                return insets;
            });
        }

        // ربط زر "إنشاء حساب" من واجهة XML
        View btnSignUp = findViewById(R.id.btn_sign_up);
        btnSignUp.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, SignUpActivity.class);
            startActivity(intent);
        });

        // ربط زر "تسجيل الدخول" من واجهة XML
        View btnLogin = findViewById(R.id.btn_log_in);
        btnLogin.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, LoginActivity.class);
            startActivity(intent);
        });

        // إعداد زر اختيار اللغة في الوسط بنظام قائمة منسدلة
        com.google.android.material.button.MaterialButton btnLang = findViewById(R.id.btn_language);
        View llOptions = findViewById(R.id.ll_language_options);
        
        updateLanguageButtonText(btnLang);
        
        // تبديل ظهور القائمة عند الضغط على الزر الرئيسي
        btnLang.setOnClickListener(v -> {
            if (llOptions.getVisibility() == View.VISIBLE) {
                llOptions.setVisibility(View.GONE);
            } else {
                llOptions.setVisibility(View.VISIBLE);
            }
        });

        // إعداد خيارات اللغات داخل القائمة المنسدلة
        findViewById(R.id.tv_lang_en).setOnClickListener(v -> changeLanguage("en"));
        findViewById(R.id.tv_lang_ar).setOnClickListener(v -> changeLanguage("ar"));
        findViewById(R.id.tv_lang_fr).setOnClickListener(v -> changeLanguage("fr"));
    }

    // دالة تغيير اللغة وإعادة تشغيل النشاط
    private void changeLanguage(String code) {
        LocaleHelper.setLocale(this, code);
        
        // إعادة تشغيل النشاط بطريقة تضمن تحديث كافة الموارد
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        finish();
        overridePendingTransition(0, 0); // إخفاء حركة الانتقال لجعلها تبدو كتحديث سريع
    }

    // تحديث نص الزر بناءً على اللغة الحالية
    private void updateLanguageButtonText(com.google.android.material.button.MaterialButton btn) {
        String lang = LocaleHelper.getLanguage(this);
        switch (lang) {
            case "ar": btn.setText("العربية"); break;
            case "fr": btn.setText("Français"); break;
            default: btn.setText("English"); break;
        }
    }
}
