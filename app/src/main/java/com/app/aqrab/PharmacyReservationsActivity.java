package com.app.aqrab;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class PharmacyReservationsActivity extends AppCompatActivity {

    private LinearLayout llReservationsContainer;
    private ProgressBar progressBar;
    private TextView tvEmpty;

    private TextView chipAll, chipPending, chipConfirmed, chipExpired;

    private FirebaseFirestore db;
    private FirebaseAuth mAuth;
    private String currentPharmacyId;
    private String selectedFilter = "ALL";

    private final List<DocumentSnapshot> allReservationsList = new ArrayList<>();

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pharmacy_reservations);

        getWindow().setStatusBarColor(Color.parseColor("#EBF5F0"));
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        View mainView = findViewById(R.id.main_reservations_layout);
        View toolbar = findViewById(R.id.ll_toolbar);
        if (mainView != null) {
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(mainView, (v, insets) -> {
                androidx.core.graphics.Insets systemBars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars());
                v.setPadding(systemBars.left, 0, systemBars.right, systemBars.bottom);
                if (toolbar != null) {
                    toolbar.setPadding(
                            toolbar.getPaddingLeft(),
                            systemBars.top + (int) (8 * getResources().getDisplayMetrics().density),
                            toolbar.getPaddingRight(),
                            (int) (8 * getResources().getDisplayMetrics().density)
                    );
                }
                return insets;
            });
        }

        db = FirebaseFirestore.getInstance();
        mAuth = FirebaseAuth.getInstance();

        initViews();
        setupFilterListeners();
        loadPharmacyReservations();
    }

    private void initViews() {
        llReservationsContainer = findViewById(R.id.ll_reservations_container);
        progressBar = findViewById(R.id.progress_bar);
        tvEmpty = findViewById(R.id.tv_empty_reservations);

        chipAll = findViewById(R.id.chip_all);
        chipPending = findViewById(R.id.chip_pending);
        chipConfirmed = findViewById(R.id.chip_confirmed);
        chipExpired = findViewById(R.id.chip_expired);

        ImageButton btnBack = findViewById(R.id.btn_back);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }
    }

    private void setupFilterListeners() {
        chipAll.setOnClickListener(v -> selectFilter("ALL"));
        chipPending.setOnClickListener(v -> selectFilter("PENDING"));
        chipConfirmed.setOnClickListener(v -> selectFilter("CONFIRMED"));
        chipExpired.setOnClickListener(v -> selectFilter("EXPIRED"));
    }

    private void selectFilter(String filter) {
        selectedFilter = filter;

        resetChipStyle(chipAll);
        resetChipStyle(chipPending);
        resetChipStyle(chipConfirmed);
        resetChipStyle(chipExpired);

        switch (filter) {
            case "ALL":
                setChipActive(chipAll);
                break;
            case "PENDING":
                setChipActive(chipPending);
                break;
            case "CONFIRMED":
                setChipActive(chipConfirmed);
                break;
            case "EXPIRED":
                setChipActive(chipExpired);
                break;
        }

        renderList();
    }

    private void resetChipStyle(TextView chip) {
        chip.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#E0E0E0")));
        chip.setTextColor(Color.parseColor("#424242"));
        chip.setTypeface(null, android.graphics.Typeface.NORMAL);
    }

    private void setChipActive(TextView chip) {
        chip.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#2E5A44")));
        chip.setTextColor(Color.WHITE);
        chip.setTypeface(null, android.graphics.Typeface.BOLD);
    }

    private void loadPharmacyReservations() {
        FirebaseUser user = mAuth.getCurrentUser();
        if (user == null) return;

        progressBar.setVisibility(View.VISIBLE);
        String userId = user.getUid();

        // 1. Check if user is owner of a Pharmacy document
        db.collection("Pharmacies").document(userId).get().addOnSuccessListener(doc -> {
            if (doc.exists()) {
                currentPharmacyId = userId;
                fetchReservationsForPharmacy(currentPharmacyId);
            } else {
                db.collection("Pharmacies").whereEqualTo("ownerId", userId).get().addOnSuccessListener(queryDocs -> {
                    if (!queryDocs.isEmpty()) {
                        currentPharmacyId = queryDocs.getDocuments().get(0).getId();
                        fetchReservationsForPharmacy(currentPharmacyId);
                    } else {
                        currentPharmacyId = userId;
                        fetchReservationsForPharmacy(currentPharmacyId);
                    }
                }).addOnFailureListener(e -> {
                    currentPharmacyId = userId;
                    fetchReservationsForPharmacy(currentPharmacyId);
                });
            }
        });
    }

    private void fetchReservationsForPharmacy(String pharmacyId) {
        db.collection("Reservations")
                .whereEqualTo("pharmacyId", pharmacyId)
                .get()
                .addOnSuccessListener(queryDocumentSnapshots -> {
                    progressBar.setVisibility(View.GONE);
                    allReservationsList.clear();

                    long currentTime = System.currentTimeMillis();

                    for (QueryDocumentSnapshot doc : queryDocumentSnapshots) {
                        String status = doc.getString("status");
                        Long expiresAtObj = doc.getLong("expiresAt");
                        long expiresAt = expiresAtObj != null ? expiresAtObj : 0L;

                        // Automatic Expiry Check: If 48h deadline has passed for confirmed reservation
                        if ("CONFIRMED".equalsIgnoreCase(status) && expiresAt > 0 && currentTime > expiresAt) {
                            db.collection("Reservations").document(doc.getId()).update("status", "EXPIRED");
                            allReservationsList.add(doc);
                        } else {
                            allReservationsList.add(doc);
                        }
                    }

                    // Sort newest first
                    java.util.Collections.sort(allReservationsList, (d1, d2) -> {
                        Long t1 = d1.getLong("timestamp");
                        Long t2 = d2.getLong("timestamp");
                        return Long.compare(t2 != null ? t2 : 0L, t1 != null ? t1 : 0L);
                    });

                    renderList();
                })
                .addOnFailureListener(e -> {
                    progressBar.setVisibility(View.GONE);
                    Toast.makeText(this, "Error loading reservations: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void renderList() {
        llReservationsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());
        int count = 0;

        for (DocumentSnapshot doc : allReservationsList) {
            String status = doc.getString("status");
            if (status == null) status = "PENDING";

            // Expiry check
            Long expiresAtObj = doc.getLong("expiresAt");
            long expiresAt = expiresAtObj != null ? expiresAtObj : 0L;
            if ("CONFIRMED".equalsIgnoreCase(status) && expiresAt > 0 && System.currentTimeMillis() > expiresAt) {
                status = "EXPIRED";
            }

            if (!selectedFilter.equals("ALL")) {
                if ("PENDING".equalsIgnoreCase(selectedFilter)) {
                    // قيد الانتظار: الحجوزات المؤكدة المنتظرة وصول المريض واستلام الدواء خلال مهلة 48h
                    if (!"CONFIRMED".equalsIgnoreCase(status) && !"PENDING".equalsIgnoreCase(status)) {
                        continue;
                    }
                } else if ("CONFIRMED".equalsIgnoreCase(selectedFilter)) {
                    // المؤكدة / المكتملة: الحجوزات التي تم استلام الدواء فيها بالفعل وتحديث المخزون
                    if (!"COMPLETED".equalsIgnoreCase(status)) {
                        continue;
                    }
                } else if ("EXPIRED".equalsIgnoreCase(selectedFilter)) {
                    // المنتهية / المرفوضة
                    if (!"EXPIRED".equalsIgnoreCase(status) && !"REJECTED".equalsIgnoreCase(status)) {
                        continue;
                    }
                }
            }

            count++;
            View itemView = inflater.inflate(R.layout.item_reservation, llReservationsContainer, false);

            TextView tvPatientName = itemView.findViewById(R.id.tv_res_patient_name);
            TextView tvDate = itemView.findViewById(R.id.tv_res_date);
            TextView tvStatus = itemView.findViewById(R.id.tv_res_status);
            TextView tvTimer = itemView.findViewById(R.id.tv_res_timer);
            TextView tvPhone = itemView.findViewById(R.id.tv_res_phone);
            TextView tvMedicine = itemView.findViewById(R.id.tv_res_medicine);
            View btnCall = itemView.findViewById(R.id.btn_call_patient);
            View llPrescriptionContainer = itemView.findViewById(R.id.ll_prescription_preview_container);
            ImageView ivPrescription = itemView.findViewById(R.id.iv_res_prescription);

            Button btnConfirm = itemView.findViewById(R.id.btn_confirm_res);
            Button btnReject = itemView.findViewById(R.id.btn_reject_res);
            Button btnComplete = itemView.findViewById(R.id.btn_complete_res);

            tvPatientName.setText(doc.getString("patientName"));
            String phoneStr = doc.getString("phone");
            tvPhone.setText(phoneStr != null ? phoneStr : "");

            Long ts = doc.getLong("timestamp");
            if (ts != null) {
                tvDate.setText(sdf.format(new Date(ts)));
            }

            String medName = doc.getString("medicineName");
            Long reqQtyObj = doc.getLong("quantity");
            int reqQty = reqQtyObj != null ? reqQtyObj.intValue() : 1;
            if (medName != null && !medName.isEmpty()) {
                tvMedicine.setText(medName + " (" + getString(R.string.quantity_label, reqQty) + ")");
            } else {
                tvMedicine.setText(getString(R.string.prescription_scan_title) + " (" + getString(R.string.quantity_label, reqQty) + ")");
            }

            // Prescription image preview
            String imageStr = doc.getString("prescriptionImage");
            if (imageStr != null && !imageStr.isEmpty()) {
                llPrescriptionContainer.setVisibility(View.VISIBLE);
                Bitmap bitmap = decodeBase64Image(imageStr);
                if (bitmap != null) {
                    ivPrescription.setImageBitmap(bitmap);
                    ivPrescription.setOnClickListener(v -> showFullImageDialog(bitmap));
                }
            } else {
                llPrescriptionContainer.setVisibility(View.GONE);
            }

            // Phone call button
            if (phoneStr != null && !phoneStr.isEmpty()) {
                btnCall.setOnClickListener(v -> {
                    Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phoneStr));
                    startActivity(dialIntent);
                });
            }

            // Status Badge & Timer
            configureStatusAndTimer(status, expiresAt, tvStatus, tvTimer);

            // Button actions setup
            String docId = doc.getId();

            if ("PENDING".equalsIgnoreCase(status)) {
                // طلب حجز جديد في انتظار رد الصيدلي: يظهر زر تأكيد الحجز ورئص الطلب
                btnConfirm.setVisibility(View.VISIBLE);
                btnReject.setVisibility(View.VISIBLE);
                btnComplete.setVisibility(View.GONE);

                btnConfirm.setText(R.string.confirm_reservation);
                btnReject.setText(R.string.reject_reservation);

                btnConfirm.setOnClickListener(v -> updateReservationStatus(docId, "CONFIRMED"));
                btnReject.setOnClickListener(v -> updateReservationStatus(docId, "REJECTED"));

            } else if ("CONFIRMED".equalsIgnoreCase(status)) {
                // تم التأكيد وبدأت مهلة 48 ساعة (قيد الانتظار): يظهر زر "استلام المريض للدواء" وزر الرفض
                btnConfirm.setVisibility(View.GONE);
                btnComplete.setVisibility(View.VISIBLE);
                btnReject.setVisibility(View.VISIBLE);

                btnComplete.setText(R.string.mark_as_completed);
                btnReject.setText(R.string.reject_reservation);

                btnComplete.setOnClickListener(v -> updateReservationStatus(docId, "COMPLETED"));
                btnReject.setOnClickListener(v -> updateReservationStatus(docId, "REJECTED"));

            } else {
                // مكتملة / منتهية / مرفوضة: إخفاء جميع الأزرار
                btnConfirm.setVisibility(View.GONE);
                btnReject.setVisibility(View.GONE);
                btnComplete.setVisibility(View.GONE);
            }

            llReservationsContainer.addView(itemView);
        }

        if (count == 0) {
            tvEmpty.setVisibility(View.VISIBLE);
        } else {
            tvEmpty.setVisibility(View.GONE);
        }
    }

    private void configureStatusAndTimer(String status, long expiresAt, TextView tvStatus, TextView tvTimer) {
        if ("PENDING".equalsIgnoreCase(status)) {
            tvStatus.setText(R.string.reservation_pending);
            tvStatus.setTextColor(Color.parseColor("#FF9800"));
            tvStatus.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#FFF8E1")));
            tvTimer.setVisibility(View.GONE);

        } else if ("CONFIRMED".equalsIgnoreCase(status)) {
            tvStatus.setText(R.string.reservation_confirmed);
            tvStatus.setTextColor(Color.parseColor("#4CAF50"));
            tvStatus.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#E8F5E9")));

            long diff = expiresAt - System.currentTimeMillis();
            if (diff > 0) {
                long hours = diff / (3600 * 1000);
                long mins = (diff % (3600 * 1000)) / (60 * 1000);
                tvTimer.setText(String.format(Locale.getDefault(), "متبقي: %d س %02d د (مهلة 48h)", hours, mins));
                tvTimer.setVisibility(View.VISIBLE);
            } else {
                tvStatus.setText(R.string.reservation_expired);
                tvStatus.setTextColor(Color.parseColor("#9E9E9E"));
                tvStatus.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#F5F5F5")));
                tvTimer.setVisibility(View.GONE);
            }

        } else if ("REJECTED".equalsIgnoreCase(status)) {
            tvStatus.setText(R.string.reservation_rejected);
            tvStatus.setTextColor(Color.parseColor("#F44336"));
            tvStatus.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#FFEBEE")));
            tvTimer.setVisibility(View.GONE);

        } else if ("EXPIRED".equalsIgnoreCase(status)) {
            tvStatus.setText(R.string.reservation_expired);
            tvStatus.setTextColor(Color.parseColor("#9E9E9E"));
            tvStatus.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#F5F5F5")));
            tvTimer.setVisibility(View.GONE);

        } else if ("COMPLETED".equalsIgnoreCase(status)) {
            tvStatus.setText(R.string.reservation_completed);
            tvStatus.setTextColor(Color.parseColor("#2196F3"));
            tvStatus.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#E3F2FD")));
            tvTimer.setVisibility(View.GONE);
        }
    }

    private void updateReservationStatus(String docId, String newStatus) {
        long now = System.currentTimeMillis();
        long expiresAt = 0L;

        if ("CONFIRMED".equalsIgnoreCase(newStatus)) {
            // 48 hours = 48 * 3600 * 1000 ms = 172800000 ms
            expiresAt = now + (48L * 60L * 60L * 1000L);
        }

        final long finalExpiresAt = expiresAt;
        progressBar.setVisibility(View.VISIBLE);

        java.util.Map<String, Object> updates = new java.util.HashMap<>();
        updates.put("status", newStatus);
        if ("CONFIRMED".equalsIgnoreCase(newStatus)) {
            updates.put("confirmedAt", now);
            updates.put("expiresAt", expiresAt);
        } else if ("COMPLETED".equalsIgnoreCase(newStatus) || "REJECTED".equalsIgnoreCase(newStatus)) {
            // Stop 48h deadline when patient collects medicine or request is rejected
            updates.put("expiresAt", 0L);
        }

        db.collection("Reservations").document(docId)
                .update(updates)
                .addOnSuccessListener(aVoid -> {
                    if ("CONFIRMED".equalsIgnoreCase(newStatus)) {
                        sendNotificationToPatient(docId, "reservation_confirmed", finalExpiresAt);
                        progressBar.setVisibility(View.GONE);
                        Toast.makeText(this, "Status updated to " + newStatus, Toast.LENGTH_SHORT).show();
                        loadPharmacyReservations();
                    } else if ("COMPLETED".equalsIgnoreCase(newStatus)) {
                        sendNotificationToPatient(docId, "reservation_completed", 0L);
                        deductInventoryForReservation(docId);
                    } else if ("REJECTED".equalsIgnoreCase(newStatus)) {
                        sendNotificationToPatient(docId, "reservation_rejected", 0L);
                        progressBar.setVisibility(View.GONE);
                        Toast.makeText(this, "Status updated to " + newStatus, Toast.LENGTH_SHORT).show();
                        loadPharmacyReservations();
                    } else {
                        progressBar.setVisibility(View.GONE);
                        Toast.makeText(this, "Status updated to " + newStatus, Toast.LENGTH_SHORT).show();
                        loadPharmacyReservations();
                    }
                })
                .addOnFailureListener(e -> {
                    progressBar.setVisibility(View.GONE);
                    Toast.makeText(this, "Error updating status: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void sendNotificationToPatient(String docId, String notifType, long expiresAt) {
        db.collection("Reservations").document(docId).get().addOnSuccessListener(doc -> {
            if (doc != null && doc.exists()) {
                String patientId = doc.getString("patientId");
                String medicineName = doc.getString("medicineName");
                String phName = doc.getString("pharmacyName");

                if (patientId != null && !patientId.isEmpty()) {
                    String medText = (medicineName != null && !medicineName.isEmpty()) ? medicineName : getString(R.string.default_requested_medicine);
                    String pharmacyStr = (phName != null && !phName.isEmpty()) ? phName : getString(R.string.default_pharmacy_name);

                    String title;
                    String message;

                    if ("reservation_completed".equals(notifType)) {
                        title = getString(R.string.notif_completed_title);
                        message = getString(R.string.notif_completed_msg, medText, pharmacyStr);
                    } else if ("reservation_rejected".equals(notifType)) {
                        title = getString(R.string.notif_rejected_title);
                        message = getString(R.string.notif_rejected_msg, medText, pharmacyStr);
                    } else {
                        title = getString(R.string.notif_confirmed_title);
                        message = getString(R.string.notif_confirmed_msg, medText, pharmacyStr);
                    }

                    java.util.Map<String, Object> notification = new java.util.HashMap<>();
                    notification.put("userId", patientId);
                    notification.put("reservationId", docId);
                    notification.put("pharmacyId", currentPharmacyId != null ? currentPharmacyId : "");
                    notification.put("pharmacyName", pharmacyStr);
                    notification.put("title", title);
                    notification.put("message", message);
                    notification.put("expiresAt", expiresAt);
                    notification.put("timestamp", System.currentTimeMillis());
                    notification.put("type", notifType);
                    notification.put("isRead", false);

                    db.collection("Notifications").add(notification);
                }
            }
        });
    }

    private void deductInventoryForReservation(String docId) {
        for (DocumentSnapshot doc : allReservationsList) {
            if (doc.getId().equals(docId)) {
                String medName = doc.getString("medicineName");
                Long reqQtyObj = doc.getLong("quantity");
                final int reservedQty = reqQtyObj != null ? reqQtyObj.intValue() : 1;

                if (medName != null && !medName.isEmpty() && currentPharmacyId != null) {
                    final String[] medNames = medName.split("[,;+\\n]");

                    db.collection("Pharmacies").document(currentPharmacyId)
                            .collection("Inventory")
                            .get()
                            .addOnSuccessListener(invDocs -> {
                                boolean updated = false;
                                for (QueryDocumentSnapshot invDoc : invDocs) {
                                    String nameInDb = invDoc.getString("name");
                                    if (nameInDb == null) continue;

                                    boolean match = false;
                                    for (String subMed : medNames) {
                                        if (isMedicineMatch(subMed.trim(), nameInDb)) {
                                            match = true;
                                            break;
                                        }
                                    }

                                    if (match) {
                                        Object qtyObj = invDoc.get("quantity");
                                        int qty = 0;
                                        if (qtyObj != null) {
                                            try { qty = Integer.parseInt(qtyObj.toString().trim()); } catch (Exception ignored) {}
                                        }
                                        int newQty = Math.max(0, qty - reservedQty);
                                        invDoc.getReference().update("quantity", String.valueOf(newQty));
                                        updated = true;
                                    }
                                }
                                progressBar.setVisibility(View.GONE);
                                if (updated) {
                                    Toast.makeText(this, R.string.reservation_completed_stock_updated, Toast.LENGTH_SHORT).show();
                                } else {
                                    Toast.makeText(this, R.string.reservation_completed_notice, Toast.LENGTH_SHORT).show();
                                }
                                loadPharmacyReservations();
                            })
                            .addOnFailureListener(e -> {
                                progressBar.setVisibility(View.GONE);
                                Toast.makeText(this, R.string.reservation_completed_notice, Toast.LENGTH_SHORT).show();
                                loadPharmacyReservations();
                            });
                    return;
                }
            }
        }
        progressBar.setVisibility(View.GONE);
        Toast.makeText(this, R.string.reservation_completed_notice, Toast.LENGTH_SHORT).show();
        loadPharmacyReservations();
    }

    private boolean isMedicineMatch(String req, String db) {
        if (req == null || db == null) return false;
        String r = req.toLowerCase().replaceAll("[^a-z0-9]", "");
        String d = db.toLowerCase().replaceAll("[^a-z0-9]", "");
        if (r.isEmpty() || d.isEmpty()) return false;
        return r.contains(d) || d.contains(r);
    }

    private Bitmap decodeBase64Image(String base64Str) {
        try {
            String clean = base64Str;
            if (base64Str.contains(",")) {
                clean = base64Str.split(",")[1];
            }
            byte[] decoded = Base64.decode(clean, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(decoded, 0, decoded.length);
        } catch (Exception e) {
            return null;
        }
    }

    private void showFullImageDialog(Bitmap bitmap) {
        if (bitmap == null) return;

        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_zoomable_image, null);
        AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
                .setView(dialogView)
                .create();

        ZoomableImageView ivZoomable = dialogView.findViewById(R.id.iv_zoomable_prescription);
        ivZoomable.setImageBitmap(bitmap);

        dialogView.findViewById(R.id.btn_close_zoom_dialog).setOnClickListener(v -> dialog.dismiss());
        dialogView.findViewById(R.id.btn_zoom_in).setOnClickListener(v -> ivZoomable.zoomIn());
        dialogView.findViewById(R.id.btn_zoom_out).setOnClickListener(v -> ivZoomable.zoomOut());
        dialogView.findViewById(R.id.btn_zoom_reset).setOnClickListener(v -> ivZoomable.fitToScreen());

        dialog.show();
    }
}
