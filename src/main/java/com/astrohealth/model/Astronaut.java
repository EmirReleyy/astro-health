package com.astrohealth.model;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Mürettebat üyesi ve ölçüm geçmişi. */
public class Astronaut {
    private final String id;
    private final String name;
    private final String role;
    private final String nationality;
    private final int age;
    private final String bloodType;
    private final String avatar;

    @JsonIgnore
    private final Deque<VitalSigns> history = new ArrayDeque<>();
    @JsonIgnore
    private final int maxHistory;

    private VitalSigns latest;
    private Severity status = Severity.NORMAL;
    /** Aktif bir acil durum senaryosu (demo amaçlı), yoksa null. */
    private String activeScenario;
    /** Bölgesel cilt sıcaklıkları (°C): head, torso, armL, armR, handL, handR, legL, legR, footL, footR, heart. */
    private java.util.Map<String, Double> thermal = java.util.Map.of();
    /** Otomatik değerlendirme ve öneriler. */
    private Diagnosis diagnosis;

    public Astronaut(String id, String name, String role, String nationality,
                     int age, String bloodType, String avatar, int maxHistory) {
        this.id = id;
        this.name = name;
        this.role = role;
        this.nationality = nationality;
        this.age = age;
        this.bloodType = bloodType;
        this.avatar = avatar;
        this.maxHistory = maxHistory;
    }

    public synchronized void addReading(VitalSigns v) {
        latest = v;
        history.addLast(v);
        while (history.size() > maxHistory) history.removeFirst();
    }

    public synchronized List<VitalSigns> getHistory() { return new ArrayList<>(history); }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getRole() { return role; }
    public String getNationality() { return nationality; }
    public int getAge() { return age; }
    public String getBloodType() { return bloodType; }
    public String getAvatar() { return avatar; }
    public VitalSigns getLatest() { return latest; }
    public Severity getStatus() { return status; }
    public void setStatus(Severity status) { this.status = status; }
    public java.util.Map<String, Double> getThermal() { return thermal; }
    public void setThermal(java.util.Map<String, Double> thermal) { this.thermal = thermal; }
    public Diagnosis getDiagnosis() { return diagnosis; }
    public void setDiagnosis(Diagnosis diagnosis) { this.diagnosis = diagnosis; }
    public String getActiveScenario() { return activeScenario; }
    public void setActiveScenario(String activeScenario) { this.activeScenario = activeScenario; }
}
