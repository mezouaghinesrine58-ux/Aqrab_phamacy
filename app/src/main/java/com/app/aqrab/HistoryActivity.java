package com.app.aqrab;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QueryDocumentSnapshot;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
public class HistoryActivity extends AppCompatActivity {

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(LocaleHelper.onAttach(newBase));
    }

    // تعريف عناصر واجهة المستخدم: حاوية القائمة ومؤشر التحميل
    private LinearLayout llHistoryList;
    private ProgressBar progressBar;
    
    // تعريف كائنات Firebase للوصول إلى قاعدة البيانات والتحقق من المستخدم
    private FirebaseFirestore db;
    private FirebaseAuth mAuth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);
        db = FirebaseFirestore.getInstance();
        mAuth = FirebaseAuth.getInstance();

        // ربط متغيرات الواجهة بالمعرفات الموجودة في ملف الـ layout
        llHistoryList = findViewById(R.id.ll_history_list_container);
        progressBar = findViewById(R.id.progress_bar);
        ImageButton btnBack = findViewById(R.id.btn_back);

        // برمجة زر الرجوع لإغلاق الشاشة والعودة للشاشة السابقة
        btnBack.setOnClickListener(v -> finish());

        // البدء بجلب بيانات سجل المبيعات من السحابة
        fetchSalesHistory();
    }
    private void fetchSalesHistory() {
        if (mAuth.getCurrentUser() == null) return;
        String userId = mAuth.getCurrentUser().getUid();
        String userEmail = mAuth.getCurrentUser().getEmail();

        progressBar.setVisibility(View.VISIBLE);

        db.collection("Pharmacies").document(userId).get().addOnSuccessListener(doc -> {
            if (doc.exists()) {
                if (doc.getString("ownerId") == null) {
                    db.collection("Pharmacies").document(userId).update("ownerId", userId, "role", "Pharmacy");
                }
                loadSalesHistoryForPharmacy(userId);
            } else {
                db.collection("Pharmacies")
                        .whereEqualTo("ownerId", userId)
                        .get()
                        .addOnSuccessListener(queryDocumentSnapshots -> {
                            if (!queryDocumentSnapshots.isEmpty()) {
                                String pharmacyId = queryDocumentSnapshots.getDocuments().get(0).getId();
                                loadSalesHistoryForPharmacy(pharmacyId);
                            } else if (userEmail != null && !userEmail.isEmpty()) {
                                db.collection("Pharmacies").whereEqualTo("email", userEmail).get().addOnSuccessListener(queryE -> {
                                    if (!queryE.isEmpty()) {
                                        com.google.firebase.firestore.DocumentSnapshot eDoc = queryE.getDocuments().get(0);
                                        eDoc.getReference().update("ownerId", userId, "role", "Pharmacy");
                                        loadSalesHistoryForPharmacy(eDoc.getId());
                                    } else {
                                        progressBar.setVisibility(View.GONE);
                                    }
                                }).addOnFailureListener(e -> progressBar.setVisibility(View.GONE));
                            } else {
                                progressBar.setVisibility(View.GONE);
                            }
                        })
                        .addOnFailureListener(e -> progressBar.setVisibility(View.GONE));
            }
        }).addOnFailureListener(e -> progressBar.setVisibility(View.GONE));
    }

    private void loadSalesHistoryForPharmacy(String pharmacyId) {
        db.collection("Pharmacies").document(pharmacyId)
                .collection("SalesHistory")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .get()
                .addOnSuccessListener(historySnapshots -> {
                    progressBar.setVisibility(View.GONE);
                    llHistoryList.removeAllViews();
                    
                    LayoutInflater inflater = LayoutInflater.from(this);
                    SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());

                    for (QueryDocumentSnapshot doc : historySnapshots) {
                        View itemView = inflater.inflate(R.layout.item_history, llHistoryList, false);
                        
                        TextView tvName = itemView.findViewById(R.id.tv_history_name);
                        TextView tvDate = itemView.findViewById(R.id.tv_history_date);
                        TextView tvDetails = itemView.findViewById(R.id.tv_history_details);
                        TextView tvTotal = itemView.findViewById(R.id.tv_history_total);

                        tvName.setText(doc.getString("medicineName"));
                        
                        Long timestamp = doc.getLong("timestamp");
                        if (timestamp != null) {
                            tvDate.setText(sdf.format(new Date(timestamp)));
                        }

                        Object qty = doc.get("quantity");
                        Object price = doc.get("pricePerUnit");
                        tvDetails.setText("Qty: " + qty + " | Price: " + price + " DA");
                        
                        Object total = doc.get("totalPrice");
                        tvTotal.setText(total + " DA");

                        llHistoryList.addView(itemView);
                    }

                    if (historySnapshots.isEmpty()) {
                        Toast.makeText(this, "لا توجد سجلات مبيعات حالياً", Toast.LENGTH_SHORT).show();
                    }
                })
                .addOnFailureListener(e -> {
                    progressBar.setVisibility(View.GONE);
                    Toast.makeText(this, "خطأ: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }
}
