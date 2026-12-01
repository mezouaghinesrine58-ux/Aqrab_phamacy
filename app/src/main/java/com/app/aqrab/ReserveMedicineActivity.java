package com.app.aqrab;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

public class ReserveMedicineActivity extends AppCompatActivity {

    private String pharmacyId;
    private String pharmacyName;
    private String medicineName;

    private EditText etPatientName;
    private EditText etPhone;
    private EditText etMedicineName;
    private EditText etRequestedQuantity;
    private FrameLayout flPreviewContainer;
    private ImageView ivPrescriptionPreview;
    private ProgressBar progressBar;
    private Button btnSubmit;

    private String base64PrescriptionImage = "";
    private FirebaseFirestore db;
    private FirebaseAuth mAuth;

    private final ActivityResultLauncher<String> imagePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri != null) {
                    processSelectedImage(uri);
                }
            }
    );

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.dialog_reserve_medicine);

        db = FirebaseFirestore.getInstance();
        mAuth = FirebaseAuth.getInstance();

        pharmacyId = getIntent().getStringExtra("PHARMACY_ID");
        pharmacyName = getIntent().getStringExtra("PHARMACY_NAME");
        medicineName = getIntent().getStringExtra("MEDICINE_NAME");

        initViews();
        loadUserData();

        if (getIntent().hasExtra("QUANTITY")) {
            int qty = getIntent().getIntExtra("QUANTITY", 1);
            if (etRequestedQuantity != null) etRequestedQuantity.setText(String.valueOf(qty));
        } else if (getIntent().hasExtra("MEDICINE_QUANTITY")) {
            int qty = getIntent().getIntExtra("MEDICINE_QUANTITY", 1);
            if (etRequestedQuantity != null) etRequestedQuantity.setText(String.valueOf(qty));
        }
    }

    private void initViews() {
        TextView tvPharmacyHeader = findViewById(R.id.tv_pharmacy_name_header);
        if (pharmacyName != null && tvPharmacyHeader != null) {
            tvPharmacyHeader.setText(pharmacyName);
        }

        etPatientName = findViewById(R.id.et_patient_name);
        etPhone = findViewById(R.id.et_phone);
        etMedicineName = findViewById(R.id.et_medicine_name);
        etRequestedQuantity = findViewById(R.id.et_requested_quantity);
        flPreviewContainer = findViewById(R.id.fl_preview_container);
        ivPrescriptionPreview = findViewById(R.id.iv_prescription_preview);
        progressBar = findViewById(R.id.progress_bar_reserve);
        btnSubmit = findViewById(R.id.btn_submit_reservation);

        if (medicineName != null && !medicineName.isEmpty()) {
            etMedicineName.setText(medicineName);
        }

        findViewById(R.id.btn_close_dialog).setOnClickListener(v -> finish());

        findViewById(R.id.btn_attach_image).setOnClickListener(v -> {
            imagePickerLauncher.launch("image/*");
        });

        findViewById(R.id.btn_remove_image).setOnClickListener(v -> {
            base64PrescriptionImage = "";
            flPreviewContainer.setVisibility(View.GONE);
            ivPrescriptionPreview.setImageDrawable(null);
        });

        btnSubmit.setOnClickListener(v -> submitReservation());
    }

    private void loadUserData() {
        FirebaseUser user = mAuth.getCurrentUser();
        if (user == null) return;

        String cachedName = getSharedPreferences("AqrabPrefs", MODE_PRIVATE).getString("user_name", "");
        if (!cachedName.isEmpty() && !"User".equalsIgnoreCase(cachedName)) {
            etPatientName.setText(cachedName);
        } else if (user.getDisplayName() != null && !user.getDisplayName().isEmpty()) {
            etPatientName.setText(user.getDisplayName());
        }

        db.collection("Users").document(user.getUid()).get().addOnSuccessListener(doc -> {
            if (doc.exists()) {
                String fullName = doc.getString("fullName");
                if (fullName != null && !fullName.isEmpty()) {
                    etPatientName.setText(fullName);
                }
                String phone = doc.getString("phone");
                if (phone != null && !phone.isEmpty()) {
                    etPhone.setText(phone);
                }
            }
        });
    }

    private void processSelectedImage(Uri uri) {
        try {
            InputStream inputStream = getContentResolver().openInputStream(uri);
            Bitmap bitmap = BitmapFactory.decodeStream(inputStream);
            if (bitmap != null) {
                Bitmap resized = getResizedBitmap(bitmap, 800);
                ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
                resized.compress(Bitmap.CompressFormat.JPEG, 70, outputStream);
                byte[] imageBytes = outputStream.toByteArray();
                base64PrescriptionImage = "data:image/jpeg;base64," + Base64.encodeToString(imageBytes, Base64.NO_WRAP);

                ivPrescriptionPreview.setImageBitmap(resized);
                flPreviewContainer.setVisibility(View.VISIBLE);

                extractInfoFromPrescription(resized);
            }
        } catch (Exception e) {
            Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show();
        }
    }

    private void extractInfoFromPrescription(Bitmap bitmap) {
        if (bitmap == null) return;
        try {
            InputImage image = InputImage.fromBitmap(bitmap, 0);
            TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            recognizer.process(image)
                    .addOnSuccessListener(visionText -> {
                        if (visionText == null) return;
                        String fullText = visionText.getText();
                        if (fullText != null && !fullText.trim().isEmpty()) {
                            int detectedQty = parseQuantityFromText(fullText);
                            if (detectedQty > 0 && etRequestedQuantity != null) {
                                etRequestedQuantity.setText(String.valueOf(detectedQty));
                                Toast.makeText(ReserveMedicineActivity.this,
                                        getString(R.string.prescription_parsed_qty, detectedQty),
                                        Toast.LENGTH_SHORT).show();
                            }
                            if (etMedicineName != null && etMedicineName.getText().toString().trim().isEmpty()) {
                                String detectedMed = parseMedicineFromText(visionText);
                                if (!detectedMed.isEmpty()) {
                                    etMedicineName.setText(detectedMed);
                                }
                            }
                        }
                    })
                    .addOnFailureListener(e -> {
                        // Silent fallback
                    });
        } catch (Exception ignored) {}
    }

    private int parseQuantityFromText(String text) {
        if (text == null) return 0;
        String lower = text.toLowerCase();

        java.util.regex.Pattern p1 = java.util.regex.Pattern.compile(
                "(?i)(?:qty|quantite|quantity|عدد|الكمية|علب|علبة|boites|boite|boxes|box|packs|pack|btes|bte)[:\\s]*(\\d+)"
        );
        java.util.regex.Matcher m1 = p1.matcher(lower);
        if (m1.find() && m1.group(1) != null) {
            try {
                int q = Integer.parseInt(m1.group(1));
                if (q > 0 && q <= 100) return q;
            } catch (Exception ignored) {}
        }

        java.util.regex.Pattern p2 = java.util.regex.Pattern.compile(
                "(?i)(\\d+)\\s*(?:علب|علبة|boites|boite|boxes|box|packs|pack|btes|bte)"
        );
        java.util.regex.Matcher m2 = p2.matcher(lower);
        if (m2.find() && m2.group(1) != null) {
            try {
                int q = Integer.parseInt(m2.group(1));
                if (q > 0 && q <= 100) return q;
            } catch (Exception ignored) {}
        }

        java.util.regex.Pattern p3 = java.util.regex.Pattern.compile(
                "(?i)(?:^|\\s)[xX*]\\s*(\\d+)|(\\d+)\\s*[xX]"
        );
        java.util.regex.Matcher m3 = p3.matcher(lower);
        if (m3.find()) {
            try {
                String g1 = m3.group(1);
                String g2 = m3.group(2);
                String valStr = g1 != null ? g1 : g2;
                if (valStr != null) {
                    int q = Integer.parseInt(valStr);
                    if (q > 0 && q <= 100) return q;
                }
            } catch (Exception ignored) {}
        }

        return 0;
    }

    private String parseMedicineFromText(Text visionText) {
        if (visionText == null) return "";
        StringBuilder sb = new StringBuilder();
        String[] ignoreList = {
                "patient", "name", "age", "sex", "gender", "date", "address", "doctor", "dr.",
                "hospital", "clinic", "diagnosis", "tel", "phone", "mobile", "weight", "height",
                "signature", "years", "old", "male", "female", "history", "notes", "rx"
        };

        for (Text.TextBlock block : visionText.getTextBlocks()) {
            for (Text.Line line : block.getLines()) {
                String lineTxt = line.getText().trim();
                String lower = lineTxt.toLowerCase();
                if (lineTxt.length() < 3) continue;

                boolean skip = false;
                for (String ignore : ignoreList) {
                    if (lower.startsWith(ignore) || lower.equalsIgnoreCase(ignore)) {
                        skip = true;
                        break;
                    }
                }
                if (skip) continue;

                java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                        "(?i)^([a-z]{3,}(?:\\s+[a-z]+)*)\\s*(\\d+\\s*(?:mg|ml|g|mcg|unit|iu|%)s?)?.*",
                        java.util.regex.Pattern.CASE_INSENSITIVE
                ).matcher(lineTxt);

                if (m.find() && m.group(1) != null) {
                    String name = m.group(1).trim();
                    if (name.length() >= 3) {
                        if (sb.length() > 0) sb.append(", ");
                        sb.append(lineTxt);
                        if (sb.length() > 100) break;
                    }
                }
            }
            if (sb.length() > 100) break;
        }
        return sb.toString();
    }

    private Bitmap getResizedBitmap(Bitmap image, int maxSize) {
        int width = image.getWidth();
        int height = image.getHeight();

        float bitmapRatio = (float) width / (float) height;
        if (bitmapRatio > 1) {
            width = maxSize;
            height = (int) (width / bitmapRatio);
        } else {
            height = maxSize;
            width = (int) (height * bitmapRatio);
        }
        return Bitmap.createScaledBitmap(image, width, height, true);
    }

    private void submitReservation() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        if (currentUser == null) {
            Toast.makeText(this, R.string.login_to_review, Toast.LENGTH_SHORT).show();
            return;
        }

        String name = etPatientName.getText().toString().trim();
        String phone = etPhone.getText().toString().trim();
        String medName = etMedicineName.getText().toString().trim();
        
        int requestedQty = 1;
        if (etRequestedQuantity != null) {
            String qStr = etRequestedQuantity.getText().toString().trim();
            if (!qStr.isEmpty()) {
                try { requestedQty = Integer.parseInt(qStr); } catch (Exception ignored) {}
            }
        }
        if (requestedQty <= 0) requestedQty = 1;
        final int finalRequestedQty = requestedQty;

        if (name.isEmpty()) {
            etPatientName.setError(getString(R.string.enter_full_name_error));
            etPatientName.requestFocus();
            return;
        }

        if (phone.isEmpty() || phone.length() < 8) {
            etPhone.setError(getString(R.string.enter_phone_error));
            etPhone.requestFocus();
            return;
        }

        if (medName.isEmpty() && base64PrescriptionImage.isEmpty()) {
            Toast.makeText(this, R.string.enter_medicine_error, Toast.LENGTH_LONG).show();
            return;
        }

        if (pharmacyId == null || pharmacyId.isEmpty()) {
            Toast.makeText(this, "Pharmacy selection error", Toast.LENGTH_SHORT).show();
            return;
        }

        btnSubmit.setEnabled(false);
        progressBar.setVisibility(View.VISIBLE);

        if (!medName.isEmpty()) {
            // Check inventory stock and active reservations for this medicine
            db.collection("Pharmacies").document(pharmacyId)
                    .collection("Inventory")
                    .get()
                    .addOnSuccessListener(queryDocumentSnapshots -> {
                        int stockCount = -1;
                        for (com.google.firebase.firestore.QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                            String nameInDb = doc.getString("name");
                            if (nameInDb != null && isMedicineMatch(medName, nameInDb)) {
                                Object qtyObj = doc.get("quantity");
                                if (qtyObj != null) {
                                    try {
                                        stockCount = Integer.parseInt(qtyObj.toString().trim());
                                    } catch (Exception ignored) {}
                                }
                                break;
                            }
                        }

                        if (stockCount == 0) {
                            btnSubmit.setEnabled(true);
                            progressBar.setVisibility(View.GONE);
                            Toast.makeText(this, R.string.reservation_out_of_stock, Toast.LENGTH_LONG).show();
                            return;
                        }

                        final int actualStock = stockCount;

                        // Check active reservations (PENDING or CONFIRMED)
                        db.collection("Reservations")
                                .whereEqualTo("pharmacyId", pharmacyId)
                                .get()
                                .addOnSuccessListener(resSnapshots -> {
                                    int activeReserved = 0;
                                    long currentTime = System.currentTimeMillis();
                                    for (com.google.firebase.firestore.QueryDocumentSnapshot rDoc : resSnapshots) {
                                        String status = rDoc.getString("status");
                                        Long expiresAtObj = rDoc.getLong("expiresAt");
                                        long expiresAt = expiresAtObj != null ? expiresAtObj : 0L;

                                        // Skip expired
                                        if ("CONFIRMED".equalsIgnoreCase(status) && expiresAt > 0 && currentTime > expiresAt) {
                                            continue;
                                        }

                                        if ("PENDING".equalsIgnoreCase(status) || "CONFIRMED".equalsIgnoreCase(status)) {
                                            String rMedName = rDoc.getString("medicineName");
                                            if (rMedName != null && isMedicineMatch(medName, rMedName)) {
                                                Long rQtyObj = rDoc.getLong("quantity");
                                                int rQty = rQtyObj != null ? rQtyObj.intValue() : 1;
                                                activeReserved += rQty;
                                            }
                                        }
                                    }

                                    if (actualStock > 0) {
                                        int availableStock = actualStock - activeReserved;
                                        if (availableStock <= 0) {
                                            btnSubmit.setEnabled(true);
                                            progressBar.setVisibility(View.GONE);
                                            Toast.makeText(this, R.string.reservation_all_reserved, Toast.LENGTH_LONG).show();
                                            return;
                                        } else if (availableStock < finalRequestedQty) {
                                            btnSubmit.setEnabled(true);
                                            progressBar.setVisibility(View.GONE);
                                            Toast.makeText(this, getString(R.string.reservation_insufficient_stock, availableStock), Toast.LENGTH_LONG).show();
                                            return;
                                        }
                                    }

                                    saveReservationToFirestore(name, phone, medName, finalRequestedQty, currentUser.getUid());
                                })
                                .addOnFailureListener(e -> saveReservationToFirestore(name, phone, medName, finalRequestedQty, currentUser.getUid()));
                    })
                    .addOnFailureListener(e -> saveReservationToFirestore(name, phone, medName, finalRequestedQty, currentUser.getUid()));
        } else {
            saveReservationToFirestore(name, phone, medName, finalRequestedQty, currentUser.getUid());
        }
    }

    private void saveReservationToFirestore(String name, String phone, String medName, int quantity, String userId) {
        String reservationId = db.collection("Reservations").document().getId();
        long now = System.currentTimeMillis();

        Map<String, Object> data = new HashMap<>();
        data.put("id", reservationId);
        data.put("pharmacyId", pharmacyId);
        data.put("pharmacyName", pharmacyName != null ? pharmacyName : "Pharmacy");
        data.put("patientId", userId);
        data.put("patientName", name);
        data.put("phone", phone);
        data.put("medicineName", medName);
        data.put("quantity", quantity);
        data.put("prescriptionImage", base64PrescriptionImage);
        data.put("status", "PENDING");
        data.put("timestamp", now);
        data.put("confirmedAt", 0L);
        data.put("expiresAt", 0L);

        db.collection("Reservations").document(reservationId)
                .set(data)
                .addOnSuccessListener(aVoid -> {
                    progressBar.setVisibility(View.GONE);
                    Toast.makeText(this, R.string.reservation_submitted_success, Toast.LENGTH_LONG).show();
                    finish();
                })
                .addOnFailureListener(e -> {
                    btnSubmit.setEnabled(true);
                    progressBar.setVisibility(View.GONE);
                    Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private boolean isMedicineMatch(String req, String db) {
        if (req == null || db == null) return false;
        String r = req.toLowerCase().replaceAll("[^a-z0-9]", "");
        String d = db.toLowerCase().replaceAll("[^a-z0-9]", "");
        if (r.isEmpty() || d.isEmpty()) return false;
        return r.contains(d) || d.contains(r);
    }
}
