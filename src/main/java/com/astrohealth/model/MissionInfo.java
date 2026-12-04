package com.astrohealth.model;

/** Görev genel bilgileri ve özet istatistikler. */
public record MissionInfo(
        String missionName,
        String spacecraft,
        long missionDay,
        double altitudeKm,
        double velocityKmh,
        long orbitCount,
        double cabinO2,
        double cabinCo2,
        double cabinTemp,
        double cabinPressure,
        int crewCount,
        int activeAlerts,
        Severity overallStatus,
        boolean shelter,          // mürettebat radyasyon sığınağında mı
        String activeEvent,       // devam eden uzay hava olayı (varsa)
        double radiationMultiplier // NASA verisinden gelen doz çarpanı
) {}
