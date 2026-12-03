package com.app.aqrab;

import android.annotation.SuppressLint; 
import android.app.Activity; 
import android.content.Context;
import android.content.Intent; 
import android.os.Bundle; 
import android.text.SpannableString; 
import android.text.TextUtils; 
import android.text.method.HideReturnsTransformationMethod; 
import android.text.method.PasswordTransformationMethod; 
import android.text.style.UnderlineSpan; 
import android.view.View; 
import android.widget.Button; 
import android.widget.EditText; 
import android.widget.ImageButton;
import android.widget.ImageView; 
import android.widget.TextView; 
import android.widget.Toast; 
import androidx.activity.result.ActivityResultLauncher; 
import androidx.activity.result.contract.ActivityResultContracts; 
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity; 

import com.google.android.gms.auth.api.signin.GoogleSignIn; 
import com.google.android.gms.auth.api.signin.GoogleSignInAccount; 
import com.google.android.gms.auth.api.signin.GoogleSignInClient; 
import com.google.android.gms.auth.api.signin.GoogleSignInOptions; 
import com.google.android.gms.common.api.ApiException; 
import com.google.android.gms.tasks.Task; 
import com.google.firebase.auth.AuthCredential; 
import com.google.firebase.auth.FirebaseAuth; 
import com.google.firebase.auth.FirebaseUser; 
import com.google.firebase.auth.GoogleAuthProvider; 
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

public class LoginActivity extends AppCompatActivity {

    // كائن المصادقة من Firebase
    private FirebaseAuth mAuth; 
    // عميل تسجيل الدخول عبر جوجل
    private GoogleSignInClient mGoogleSignInClient; 
    // مشغل استلام نتيجة اختيار حساب جوجل
    private ActivityResultLauncher<Intent> googleSignInLauncher; 

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_log_in);

        // تهيئة Firebase Auth
        mAuth = FirebaseAuth.getInstance(); 

        // زر العودة للشاشة السابقة
        ImageButton btnBack = findViewById(R.id.btn_back);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        // إعدادات تسجيل الدخول بجوجل
        GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestIdToken(getString(R.string.default_web_client_id)) 
                .requestEmail() 
                .build();

        mGoogleSignInClient = GoogleSignIn.getClient(this, gso); 

        // تعريف معالج نتيجة تسجيل جوجل
        googleSignInLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == Activity.RESULT_OK) { 
                        Intent data = result.getData(); 
                        Task<GoogleSignInAccount> task = GoogleSignIn.getSignedInAccountFromIntent(data); 
                        try {
                            GoogleSignInAccount account = task.getResult(ApiException.class); 
                            if (account != null) {
                                firebaseAuthWithGoogle(account.getIdToken()); // ربط توكن جوجل بـ Firebase
                            }
                        } catch (ApiException e) { 
                            Toast.makeText(LoginActivity.this, "Google login failed " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    }
                }
        );

        // تفعيل زر جوجل
        View googleButton = findViewById(R.id.google_button_id); 
        if (googleButton != null) {
            googleButton.setOnClickListener(v -> signInWithGoogle()); 
        }

        // ربط عناصر الواجهة (إيميل، كلمة مرور، نسيان كلمة السر)
        TextView tvForgotPassword = findViewById(R.id.tv_forgot_password); 
        EditText etEmail = findViewById(R.id.et_email); 
        EditText etPassword = findViewById(R.id.et_password); 
        ImageView ivShowPassword = findViewById(R.id.iv_show_password); 

        // تبديل رؤية كلمة المرور عند ضغط أيقونة العين
        ivShowPassword.setOnClickListener(new View.OnClickListener() {
            private boolean isPasswordVisible = false; 

            @Override
            public void onClick(View v) {
                if (isPasswordVisible) {
                    etPassword.setTransformationMethod(PasswordTransformationMethod.getInstance()); 
                } else {
                    etPassword.setTransformationMethod(HideReturnsTransformationMethod.getInstance()); 
                }
                isPasswordVisible = !isPasswordVisible; 
                etPassword.setSelection(etPassword.getText().length()); 
            }
        });

        // وظيفة استعادة كلمة المرور عبر البريد
        tvForgotPassword.setOnClickListener(v -> {
            String email = etEmail.getText().toString().trim(); 
            if (TextUtils.isEmpty(email)) { 
                Toast.makeText(LoginActivity.this, R.string.enter_email_reset, Toast.LENGTH_SHORT).show();
                return;
            }
            mAuth.sendPasswordResetEmail(email) 
                    .addOnCompleteListener(task -> {
                        if (task.isSuccessful()) {
                            Toast.makeText(LoginActivity.this, R.string.reset_email_sent, Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(LoginActivity.this, R.string.failed_reset_email, Toast.LENGTH_SHORT).show();
                        }
                    });
        });

        // تفعيل رابط "Sign up" للذهاب لصفحة التسجيل
        TextView tvSignUpLink = findViewById(R.id.tv_sign_up_link);
        if (tvSignUpLink != null) {
            SpannableString content = new SpannableString(tvSignUpLink.getText().toString()); 
            content.setSpan(new UnderlineSpan(), 0, content.length(), 0); 
            tvSignUpLink.setText(content); 
            tvSignUpLink.setOnClickListener(v -> {
                Intent intent = new Intent(LoginActivity.this, SignUpActivity.class); 
                startActivity(intent);
            });
        }

        // وظيفة زر تسجيل الدخول الأساسي
        Button btnLogin = findViewById(R.id.btn_login_submit);
        btnLogin.setOnClickListener(v -> {
            String email = etEmail.getText().toString().trim();
            String password = etPassword.getText().toString().trim();
            
            // التحقق من الحقول
            if (TextUtils.isEmpty(email) || TextUtils.isEmpty(password)) {
                Toast.makeText(LoginActivity.this, R.string.fill_fields, Toast.LENGTH_SHORT).show();
                return;
            }

            btnLogin.setEnabled(false);
            btnLogin.setText(R.string.logging_in);

            // محاولة تسجيل الدخول بـ Firebase
            mAuth.signInWithEmailAndPassword(email, password)
                    .addOnCompleteListener(this, task -> {
                        btnLogin.setEnabled(true);
                        btnLogin.setText("Login");

                        if (task.isSuccessful()) {
                            FirebaseUser user = mAuth.getCurrentUser();
                            if (user != null) {
                                String userId = user.getUid();
                                String defaultName = email.contains("@") ? email.split("@")[0] : email;
                                checkUserRoleAndNavigate(userId, defaultName, email);
                            }
                        } else {
                            String error = task.getException() != null ? task.getException().getMessage() : "Auth Failed";
                            Toast.makeText(LoginActivity.this, "Login Error: " + error, Toast.LENGTH_LONG).show();
                        }
                    });
        });
    }

    private void checkUserRoleAndNavigate(String userId, String defaultName, String email) {
        android.content.SharedPreferences prefs = getSharedPreferences("AqrabPrefs", MODE_PRIVATE);
        
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        // 1. البحث أولاً في مجموعة الصيدليات "Pharmacies" بالوثيقة المباشرة
        db.collection("Pharmacies").document(userId).get().addOnSuccessListener(docP -> {
            if (docP.exists()) {
                navigateToPharmacy(prefs, docP, userId, defaultName);
            } else {
                // 2. البحث في مجموعة "Pharmacies" عبر ownerId
                db.collection("Pharmacies").whereEqualTo("ownerId", userId).get().addOnSuccessListener(queryP -> {
                    if (!queryP.isEmpty()) {
                        navigateToPharmacy(prefs, queryP.getDocuments().get(0), userId, defaultName);
                    } else {
                        // 3. البحث في مجموعة "Pharmacies" عبر البريد الإلكتروني (في حال تم إنشاؤها بمعرف مختلف)
                        if (!TextUtils.isEmpty(email)) {
                            db.collection("Pharmacies").whereEqualTo("email", email).get().addOnSuccessListener(queryE -> {
                                if (!queryE.isEmpty()) {
                                    com.google.firebase.firestore.DocumentSnapshot eDoc = queryE.getDocuments().get(0);
                                    eDoc.getReference().update("ownerId", userId, "role", "Pharmacy");
                                    navigateToPharmacy(prefs, eDoc, userId, defaultName);
                                } else {
                                    checkUsersCollection(db, prefs, userId, defaultName, email);
                                }
                            }).addOnFailureListener(e -> checkUsersCollection(db, prefs, userId, defaultName, email));
                        } else {
                            checkUsersCollection(db, prefs, userId, defaultName, email);
                        }
                    }
                }).addOnFailureListener(e -> checkUsersCollection(db, prefs, userId, defaultName, email));
            }
        }).addOnFailureListener(e -> checkUsersCollection(db, prefs, userId, defaultName, email));
    }

    private void navigateToPharmacy(android.content.SharedPreferences prefs, com.google.firebase.firestore.DocumentSnapshot docP, String userId, String defaultName) {
        String fetchedPName = docP.getString("pharmacyName");
        if (TextUtils.isEmpty(fetchedPName)) fetchedPName = docP.getString("fullName");
        String pName = TextUtils.isEmpty(fetchedPName) ? defaultName : fetchedPName;

        if (docP.getString("ownerId") == null) {
            docP.getReference().update("ownerId", userId, "role", "Pharmacy");
        }

        prefs.edit()
                .putString("user_role", "Pharmacy")
                .putString("user_name", pName)
                .putString("pharmacy_name", pName)
                .apply();

        Intent intent = new Intent(LoginActivity.this, PharmacyActivity.class);
        intent.putExtra("PHARMACY_NAME", pName);
        startActivity(intent);
        finish();
    }

    private void checkUsersCollection(FirebaseFirestore db, android.content.SharedPreferences prefs, String userId, String defaultName, String email) {
        db.collection("Users").document(userId).get().addOnSuccessListener(doc -> {
            if (doc.exists()) {
                String role = doc.getString("role");
                if ("Pharmacy".equalsIgnoreCase(role)) {
                    String pName = doc.getString("pharmacyName");
                    if (TextUtils.isEmpty(pName)) pName = doc.getString("fullName");
                    if (TextUtils.isEmpty(pName)) pName = defaultName;

                    prefs.edit()
                            .putString("user_role", "Pharmacy")
                            .putString("user_name", pName)
                            .putString("pharmacy_name", pName)
                            .apply();

                    Intent intent = new Intent(LoginActivity.this, PharmacyActivity.class);
                    intent.putExtra("PHARMACY_NAME", pName);
                    startActivity(intent);
                    finish();
                } else {
                    String fetchedName = doc.getString("fullName");
                    String name = TextUtils.isEmpty(fetchedName) ? defaultName : fetchedName;

                    prefs.edit()
                            .putString("user_role", "Patient")
                            .putString("user_name", name)
                            .apply();

                    Intent intent = new Intent(LoginActivity.this, PatientActivity.class);
                    intent.putExtra("user_name", name);
                    startActivity(intent);
                    finish();
                }
            } else {
                showRoleSelectionDialog(userId, defaultName, email);
            }
        }).addOnFailureListener(e -> showRoleSelectionDialog(userId, defaultName, email));
    }

    private void showRoleSelectionDialog(String userId, String defaultName, String email) {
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

        btnPatient.setOnClickListener(v -> {
            dialog.dismiss();
            android.content.SharedPreferences prefs = getSharedPreferences("AqrabPrefs", MODE_PRIVATE);
            Map<String, Object> userData = new HashMap<>();
            userData.put("fullName", defaultName);
            userData.put("email", email);
            userData.put("role", "Patient");
            userData.put("createdAt", System.currentTimeMillis());

            FirebaseFirestore.getInstance().collection("Users").document(userId).set(userData)
                    .addOnSuccessListener(aVoid -> {
                        prefs.edit()
                                .putString("user_role", "Patient")
                                .putString("user_name", defaultName)
                                .apply();
                        Intent intent = new Intent(LoginActivity.this, PatientActivity.class);
                        intent.putExtra("user_name", defaultName);
                        startActivity(intent);
                        finish();
                    });
        });

        btnPharmacy.setOnClickListener(v -> {
            dialog.dismiss();
            android.content.SharedPreferences prefs = getSharedPreferences("AqrabPrefs", MODE_PRIVATE);
            Map<String, Object> userData = new HashMap<>();
            userData.put("pharmacyName", defaultName);
            userData.put("fullName", defaultName);
            userData.put("ownerId", userId);
            userData.put("email", email);
            userData.put("role", "Pharmacy");
            userData.put("createdAt", System.currentTimeMillis());

            FirebaseFirestore.getInstance().collection("Pharmacies").document(userId).set(userData)
                    .addOnSuccessListener(aVoid -> {
                        FirebaseFirestore.getInstance().collection("Users").document(userId).set(userData);
                        prefs.edit()
                                .putString("user_role", "Pharmacy")
                                .putString("user_name", defaultName)
                                .putString("pharmacy_name", defaultName)
                                .apply();
                        Intent intent = new Intent(LoginActivity.this, PharmacyActivity.class);
                        intent.putExtra("PHARMACY_NAME", defaultName);
                        startActivity(intent);
                        finish();
                    });
        });

        dialog.show();
    }

    // دالة فتح واجهة اختيار حساب جوجل
    private void signInWithGoogle() {
        mGoogleSignInClient.signOut().addOnCompleteListener(this, task -> {
            Intent signInIntent = mGoogleSignInClient.getSignInIntent(); 
            googleSignInLauncher.launch(signInIntent); 
        });
    }

    // دالة ربط بيانات جوجل بـ Firebase Auth والتوجيه التلقائي
    private void firebaseAuthWithGoogle(String idToken) {
        AuthCredential credential = GoogleAuthProvider.getCredential(idToken, null); 
        mAuth.signInWithCredential(credential) 
                .addOnCompleteListener(this, task -> {
                    if (task.isSuccessful()) { 
                        FirebaseUser user = mAuth.getCurrentUser(); 
                        if (user != null) {
                            String displayName = (user.getDisplayName() != null) ? user.getDisplayName() : "User";
                            String email = (user.getEmail() != null) ? user.getEmail() : "";
                            checkUserRoleAndNavigate(user.getUid(), displayName, email);
                        }
                    } else {
                        Toast.makeText(LoginActivity.this, "Authentication failed", Toast.LENGTH_SHORT).show();
                    }
                });
    }
}
