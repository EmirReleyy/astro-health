package com.astrohealth.model;

import java.time.Instant;

/**
 * Tek bir ölçüm anındaki vital değerler.
 *
 * @param heartRate        Nabız (bpm)
 * @param spo2             Kan oksijen satürasyonu (%)
 * @param bodyTemp         Vücut sıcaklığı (°C)
 * @param systolic         Sistolik tansiyon (mmHg)
 * @param diastolic        Diastolik tansiyon (mmHg)
 * @param respirationRate  Solunum hızı (nefes/dk)
 * @param radiationDose    Kümülatif radyasyon dozu (mSv)
 * @param stressLevel      Stres indeksi (0-100)
 * @param sleepHours       Son 24 saatteki uyku (saat)
 */
public record VitalSigns(
        Instant timestamp,
        double heartRate,
        double spo2,
        double bodyTemp,
        double systolic,
        double diastolic,
        double respirationRate,
        double radiationDose,
        double stressLevel,
        double sleepHours
) {}
