package com.app.aqrab;

public class Reservation {
    private String id;
    private String pharmacyId;
    private String pharmacyName;
    private String patientId;
    private String patientName;
    private String phone;
    private String medicineName;
    private String prescriptionImage; // Base64 string or image URL
    private String status; // "PENDING", "CONFIRMED", "REJECTED", "EXPIRED", "COMPLETED"
    private int quantity = 1;
    private long timestamp;
    private long confirmedAt;
    private long expiresAt;
    private String rejectionReason;

    public Reservation() {
        // Required for Firestore serialization
    }

    public Reservation(String id, String pharmacyId, String pharmacyName, String patientId,
                       String patientName, String phone, String medicineName, String prescriptionImage,
                       String status, long timestamp, long confirmedAt, long expiresAt) {
        this.id = id;
        this.pharmacyId = pharmacyId;
        this.pharmacyName = pharmacyName;
        this.patientId = patientId;
        this.patientName = patientName;
        this.phone = phone;
        this.medicineName = medicineName;
        this.prescriptionImage = prescriptionImage;
        this.status = status;
        this.timestamp = timestamp;
        this.confirmedAt = confirmedAt;
        this.expiresAt = expiresAt;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getPharmacyId() { return pharmacyId; }
    public void setPharmacyId(String pharmacyId) { this.pharmacyId = pharmacyId; }

    public String getPharmacyName() { return pharmacyName; }
    public void setPharmacyName(String pharmacyName) { this.pharmacyName = pharmacyName; }

    public String getPatientId() { return patientId; }
    public void setPatientId(String patientId) { this.patientId = patientId; }

    public String getPatientName() { return patientName; }
    public void setPatientName(String patientName) { this.patientName = patientName; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getMedicineName() { return medicineName; }
    public void setMedicineName(String medicineName) { this.medicineName = medicineName; }

    public String getPrescriptionImage() { return prescriptionImage; }
    public void setPrescriptionImage(String prescriptionImage) { this.prescriptionImage = prescriptionImage; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public int getQuantity() { return quantity <= 0 ? 1 : quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    public long getConfirmedAt() { return confirmedAt; }
    public void setConfirmedAt(long confirmedAt) { this.confirmedAt = confirmedAt; }

    public long getExpiresAt() { return expiresAt; }
    public void setExpiresAt(long expiresAt) { this.expiresAt = expiresAt; }

    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }

    public boolean isExpired() {
        if ("CONFIRMED".equalsIgnoreCase(status) && expiresAt > 0) {
            return System.currentTimeMillis() > expiresAt;
        }
        return false;
    }

    public String getRemainingTimeText() {
        if (!"CONFIRMED".equalsIgnoreCase(status) || expiresAt <= 0) {
            return "";
        }
        long diff = expiresAt - System.currentTimeMillis();
        if (diff <= 0) {
            return "منتهي الصلاحية";
        }
        long hours = diff / (3600 * 1000);
        long mins = (diff % (3600 * 1000)) / (60 * 1000);
        return String.format(java.util.Locale.getDefault(), "متبقي: %d س %02d د", hours, mins);
    }
}
