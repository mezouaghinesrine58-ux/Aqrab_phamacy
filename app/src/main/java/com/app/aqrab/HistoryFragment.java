package com.app.aqrab;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.Base64;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.cardview.widget.CardView;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.QuerySnapshot;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class HistoryFragment extends Fragment {
    private LinearLayout llHistoryList;
    private ProgressBar progressBar;

    private FirebaseFirestore db;
    private FirebaseAuth mAuth;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_history, container, false);

        db = FirebaseFirestore.getInstance();
        mAuth = FirebaseAuth.getInstance();

        llHistoryList = view.findViewById(R.id.ll_history_list_container);
        progressBar = view.findViewById(R.id.progress_bar);

        fetchPatientHistory();

        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        fetchPatientHistory();
    }

    private void fetchPatientHistory() {
        if (mAuth.getCurrentUser() == null) return;
        String userId = mAuth.getCurrentUser().getUid();

        progressBar.setVisibility(View.VISIBLE);

        Task<QuerySnapshot> task1 = db.collection("MedicineRequests")
                .whereEqualTo("patientId", userId)
                .get();

        Task<QuerySnapshot> task2 = db.collection("PatientHistory")
                .whereEqualTo("patientId", userId)
                .get();

        Task<QuerySnapshot> task3 = db.collection("Reservations")
                .whereEqualTo("patientId", userId)
                .get();

        Tasks.whenAllSuccess(task1, task2, task3).addOnSuccessListener(results -> {
            if (!isAdded()) return;

            progressBar.setVisibility(View.GONE);
            llHistoryList.removeAllViews();

            List<DocumentSnapshot> allItems = new ArrayList<>();
            for (Object res : results) {
                allItems.addAll(((QuerySnapshot) res).getDocuments());
            }

            Collections.sort(allItems, (d1, d2) -> {
                Long t1 = d1.getLong("timestamp");
                Long t2 = d2.getLong("timestamp");
                return Long.compare(t2 != null ? t2 : 0L, t1 != null ? t1 : 0L);
            });

            LayoutInflater inflater = LayoutInflater.from(getContext());
            SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());

            for (DocumentSnapshot doc : allItems) {
                View itemView = inflater.inflate(R.layout.item_history, llHistoryList, false);

                TextView tvTitle = itemView.findViewById(R.id.tv_history_name);
                TextView tvDate = itemView.findViewById(R.id.tv_history_date);
                TextView tvDetails = itemView.findViewById(R.id.tv_history_details);
                TextView tvStatus = itemView.findViewById(R.id.tv_history_total);
                ImageView ivIcon = itemView.findViewById(R.id.iv_history_icon);

                Long ts = doc.getLong("timestamp");
                if (ts != null) tvDate.setText(sdf.format(new Date(ts)));

                if (doc.contains("pharmacyId") && doc.contains("patientName")) {
                    String phName = doc.getString("pharmacyName");
                    String medName = doc.getString("medicineName");
                    if (medName == null || medName.isEmpty()) medName = getString(R.string.reserve_medicine);

                    tvTitle.setText(phName != null ? phName + ": " + medName : medName);
                    ivIcon.setImageResource(R.drawable.ic_reservation);

                    String status = doc.getString("status");
                    if (status == null) status = "PENDING";
                    Long expiresAtObj = doc.getLong("expiresAt");
                    long expiresAt = expiresAtObj != null ? expiresAtObj : 0L;

                    if ("CONFIRMED".equalsIgnoreCase(status) && expiresAt > 0 && System.currentTimeMillis() > expiresAt) {
                        status = "EXPIRED";
                        db.collection("Reservations").document(doc.getId()).update("status", "EXPIRED");
                    }

                    if ("PENDING".equalsIgnoreCase(status)) {
                        tvDetails.setText(R.string.reservation_pending);
                        tvStatus.setText(R.string.status_pending);
                        tvStatus.setTextColor(Color.parseColor("#FF9800"));
                        ivIcon.setColorFilter(Color.parseColor("#FF9800"));
                    } else if ("CONFIRMED".equalsIgnoreCase(status)) {
                        long diff = expiresAt - System.currentTimeMillis();
                        if (diff > 0) {
                            long hours = diff / (3600 * 1000);
                            long mins = (diff % (3600 * 1000)) / (60 * 1000);
                            tvDetails.setText(getString(R.string.history_res_confirmed_details, hours, mins));
                        } else {
                            tvDetails.setText(R.string.history_res_expired_details);
                        }
                        tvStatus.setText(R.string.status_confirmed);
                        tvStatus.setTextColor(Color.parseColor("#4CAF50"));
                        ivIcon.setColorFilter(Color.parseColor("#4CAF50"));
                    } else if ("REJECTED".equalsIgnoreCase(status)) {
                        tvDetails.setText(R.string.history_res_rejected_details);
                        tvStatus.setText(R.string.status_rejected);
                        tvStatus.setTextColor(Color.RED);
                        ivIcon.setColorFilter(Color.RED);
                    } else if ("EXPIRED".equalsIgnoreCase(status)) {
                        tvDetails.setText(R.string.history_res_expired_details);
                        tvStatus.setText(R.string.status_expired);
                        tvStatus.setTextColor(Color.GRAY);
                        ivIcon.setColorFilter(Color.GRAY);
                    } else if ("COMPLETED".equalsIgnoreCase(status)) {
                        tvDetails.setText(R.string.history_res_completed_details);
                        tvStatus.setText(R.string.status_completed);
                        tvStatus.setTextColor(Color.parseColor("#2196F3"));
                        ivIcon.setColorFilter(Color.parseColor("#2196F3"));
                    }

                    itemView.setOnClickListener(v -> showHistoryDetailsDialog(doc));
                    llHistoryList.addView(itemView);
                    continue;
                }

                String type = doc.getString("type");
                if (type == null) {
                    String medName = doc.getString("displayName");
                    if (medName == null) medName = doc.getString("medicineName");
                    tvTitle.setText(medName != null ? medName : getString(R.string.medicine_request_title));
                    tvDetails.setText(R.string.stock_request_type);
                    ivIcon.setImageResource(R.drawable.ic_history);
                    ivIcon.setColorFilter(Color.parseColor("#FFC107"));

                    String status = doc.getString("status");
                    if (status != null) {
                        tvStatus.setText(status.toUpperCase());
                        tvStatus.setTextColor(status.equalsIgnoreCase("fulfilled") ? Color.parseColor("#4CAF50") : Color.parseColor("#FF9800"));
                    }
                } else if (type.equals("search")) {
                    tvTitle.setText(getString(R.string.search_history_title, doc.getString("query")));
                    Long count = doc.getLong("resultCount");
                    tvDetails.setText(getString(R.string.found_ph_count_history, (count != null ? count.intValue() : 0)));
                    tvStatus.setText(R.string.quick_search);
                    tvStatus.setTextColor(Color.GRAY);
                    ivIcon.setImageResource(R.drawable.ic_search);
                    ivIcon.setColorFilter(Color.parseColor("#2E5A44"));
                } else if (type.equals("prescription")) {
                    List<String> meds = (List<String>) doc.get("medicines");
                    tvTitle.setText(R.string.prescription_scan_title);
                    if (meds != null && !meds.isEmpty()) {
                        tvDetails.setText(getString(R.string.prescription_scan_desc, meds.size()));
                    } else {
                        tvDetails.setText(R.string.no_meds_detected);
                    }

                    Long count = doc.getLong("resultCount");
                    int c = (count != null) ? count.intValue() : 0;
                    tvStatus.setText(c > 0 ? getString(R.string.found_status) : getString(R.string.no_results_status));
                    tvStatus.setTextColor(c > 0 ? Color.parseColor("#4CAF50") : Color.RED);

                    ivIcon.setImageResource(R.drawable.ic_scan);
                    ivIcon.setColorFilter(Color.parseColor("#2E5A44"));
                }

                itemView.setOnClickListener(v -> showHistoryDetailsDialog(doc));
                llHistoryList.addView(itemView);
            }

            if (allItems.isEmpty()) {
                showEmptyState();
            }
        }).addOnFailureListener(e -> {
            if (isAdded()) {
                progressBar.setVisibility(View.GONE);
                Toast.makeText(getContext(), "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showHistoryDetailsDialog(DocumentSnapshot doc) {
        if (getContext() == null || doc == null) return;

        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_history_details, null);
        AlertDialog dialog = new AlertDialog.Builder(getContext())
                .setView(dialogView)
                .create();

        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }

        TextView tvTitle = dialogView.findViewById(R.id.tv_dialog_title);
        TextView tvDate = dialogView.findViewById(R.id.tv_dialog_date);
        ImageView btnClose = dialogView.findViewById(R.id.btn_close_dialog);
        CardView cardImage = dialogView.findViewById(R.id.card_prescription_image);
        ImageView ivImage = dialogView.findViewById(R.id.iv_prescription_image);
        LinearLayout llContent = dialogView.findViewById(R.id.ll_dialog_content);
        Button btnAction = dialogView.findViewById(R.id.btn_dialog_action);

        btnClose.setOnClickListener(v -> dialog.dismiss());

        SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault());
        Long ts = doc.getLong("timestamp");
        if (ts != null) {
            tvDate.setText(sdf.format(new Date(ts)));
        }

        if (doc.contains("pharmacyId") && doc.contains("patientName")) {
            tvTitle.setText(R.string.reservation_dialog_title);

            String prescriptionImage = doc.getString("prescriptionImage");
            if (prescriptionImage != null && !prescriptionImage.isEmpty()) {
                cardImage.setVisibility(View.VISIBLE);
                Bitmap bitmap = decodeBase64Image(prescriptionImage);
                if (bitmap != null) {
                    ivImage.setImageBitmap(bitmap);
                    ivImage.setOnClickListener(v -> showZoomableImageDialog(bitmap));
                } else {
                    cardImage.setVisibility(View.GONE);
                }
            } else {
                cardImage.setVisibility(View.GONE);
            }

            String phName = doc.getString("pharmacyName");
            String patientName = doc.getString("patientName");
            String phone = doc.getString("phone");
            String medName = doc.getString("medicineName");
            String status = doc.getString("status");
            Long expiresAtObj = doc.getLong("expiresAt");
            long expiresAt = expiresAtObj != null ? expiresAtObj : 0L;

            if ("CONFIRMED".equalsIgnoreCase(status) && expiresAt > 0 && System.currentTimeMillis() > expiresAt) {
                status = "EXPIRED";
            }

            if (phName != null) addDetailValueRow(llContent, getString(R.string.pharmacy_label, phName));
            if (patientName != null) addDetailValueRow(llContent, getString(R.string.full_name_label, patientName));
            if (phone != null) addDetailValueRow(llContent, getString(R.string.phone_number_label, phone));
            if (medName != null && !medName.isEmpty()) addDetailValueRow(llContent, getString(R.string.medicine_name_label, medName));

            if ("CONFIRMED".equalsIgnoreCase(status) && expiresAt > 0) {
                long diff = expiresAt - System.currentTimeMillis();
                long hours = diff / (3600 * 1000);
                long mins = (diff % (3600 * 1000)) / (60 * 1000);
                addDetailValueRow(llContent, getString(R.string.remaining_time_label, hours, mins));
            }

            addDetailValueRow(llContent, getString(R.string.deadline_48h_notice));

            if ("PENDING".equalsIgnoreCase(status)) {
                btnAction.setVisibility(View.VISIBLE);
                btnAction.setText(R.string.cancel_reservation);
                btnAction.setOnClickListener(v -> {
                    dialog.dismiss();
                    db.collection("Reservations").document(doc.getId()).delete()
                            .addOnSuccessListener(a -> {
                                Toast.makeText(getContext(), R.string.reservation_cancelled_toast, Toast.LENGTH_SHORT).show();
                                fetchPatientHistory();
                            });
                });
            } else {
                btnAction.setVisibility(View.GONE);
            }

            dialog.show();
            return;
        }

        String type = doc.getString("type");

        if ("prescription".equals(type)) {
            tvTitle.setText(R.string.prescription_details_title);

            String imageUri = doc.getString("imageUri");
            if (imageUri != null && !imageUri.trim().isEmpty()) {
                cardImage.setVisibility(View.VISIBLE);
                Glide.with(this)
                        .load(imageUri)
                        .placeholder(R.drawable.ic_scan)
                        .into(ivImage);
            } else {
                cardImage.setVisibility(View.GONE);
            }

            List<String> medicines = (List<String>) doc.get("medicines");
            int medCount = (medicines != null) ? medicines.size() : 0;

            addDetailSectionHeader(llContent, getString(R.string.detected_medicines_label, medCount));

            if (medicines != null && !medicines.isEmpty()) {
                for (String med : medicines) {
                    addMedicineItemRow(llContent, med);
                }
            } else {
                addDetailValueRow(llContent, getString(R.string.no_meds_detected));
            }

            Long count = doc.getLong("resultCount");
            int c = (count != null) ? count.intValue() : 0;
            addDetailValueRow(llContent, getString(R.string.pharmacies_found_label, c));

            if (medicines != null && !medicines.isEmpty()) {
                btnAction.setVisibility(View.VISIBLE);
                btnAction.setText(R.string.search_pharmacies);
                btnAction.setOnClickListener(v -> {
                    dialog.dismiss();
                    Intent intent = new Intent(getContext(), NearbyPharmaciesActivity.class);
                    intent.putStringArrayListExtra("MED_NAMES", new ArrayList<>(medicines));
                    startActivity(intent);
                });
            }

        } else if ("search".equals(type)) {
            tvTitle.setText(R.string.search_details_title);
            cardImage.setVisibility(View.GONE);

            String query = doc.getString("query");
            Long count = doc.getLong("resultCount");
            int c = (count != null) ? count.intValue() : 0;

            if (query != null && !query.isEmpty()) {
                addDetailValueRow(llContent, getString(R.string.search_query_label, query));
            }
            addDetailValueRow(llContent, getString(R.string.pharmacies_found_label, c));

            if (query != null && !query.isEmpty()) {
                btnAction.setVisibility(View.VISIBLE);
                btnAction.setText(R.string.search_again);
                btnAction.setOnClickListener(v -> {
                    dialog.dismiss();
                    Intent intent = new Intent(getContext(), NearbyPharmaciesActivity.class);
                    intent.putExtra("SEARCH_QUERY", query);
                    startActivity(intent);
                });
            }

        } else {
            tvTitle.setText(R.string.request_details_title);
            cardImage.setVisibility(View.GONE);

            String medName = doc.getString("displayName");
            if (medName == null) medName = doc.getString("medicineName");
            if (medName == null) medName = getString(R.string.medicine_request_title);

            String status = doc.getString("status");
            if (status == null) status = "Pending";

            addDetailValueRow(llContent, getString(R.string.requested_medicine_label, medName));
            addDetailValueRow(llContent, getString(R.string.request_status_label, status.toUpperCase()));

            String finalMedName = medName;
            btnAction.setVisibility(View.VISIBLE);
            btnAction.setText(R.string.search_pharmacies);
            btnAction.setOnClickListener(v -> {
                dialog.dismiss();
                Intent intent = new Intent(getContext(), NearbyPharmaciesActivity.class);
                intent.putExtra("SEARCH_QUERY", finalMedName);
                startActivity(intent);
            });
        }

        dialog.show();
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

    private void showZoomableImageDialog(Bitmap bitmap) {
        if (getContext() == null || bitmap == null) return;

        View dialogView = LayoutInflater.from(getContext()).inflate(R.layout.dialog_zoomable_image, null);
        AlertDialog dialog = new AlertDialog.Builder(getContext(), android.R.style.Theme_Black_NoTitleBar_Fullscreen)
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

    private void addDetailSectionHeader(LinearLayout parent, String title) {
        if (getContext() == null) return;
        TextView tv = new TextView(getContext());
        tv.setText(title);
        tv.setTextSize(14);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setTextColor(Color.parseColor("#2E5A44"));
        tv.setPadding(0, 12, 0, 8);
        parent.addView(tv);
    }

    private void addMedicineItemRow(LinearLayout parent, String medicineName) {
        if (getContext() == null) return;
        TextView tv = new TextView(getContext());
        tv.setText(String.format(Locale.getDefault(), "• %s", medicineName));
        tv.setTextSize(13);
        tv.setTextColor(Color.parseColor("#424242"));
        tv.setPadding(12, 4, 12, 4);
        parent.addView(tv);
    }

    private void addDetailValueRow(LinearLayout parent, String text) {
        if (getContext() == null) return;
        TextView tv = new TextView(getContext());
        tv.setText(text);
        tv.setTextSize(14);
        tv.setTextColor(Color.parseColor("#333333"));
        tv.setPadding(0, 6, 0, 6);
        parent.addView(tv);
    }

    private void showEmptyState() {
        if (getContext() == null) return;
        TextView tvEmpty = new TextView(getContext());
        tvEmpty.setText(R.string.no_history_found);
        tvEmpty.setPadding(0, 100, 0, 0);
        tvEmpty.setGravity(android.view.Gravity.CENTER);
        tvEmpty.setTextColor(Color.GRAY);
        llHistoryList.addView(tvEmpty);
    }
}
