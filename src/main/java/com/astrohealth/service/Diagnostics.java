package com.astrohealth.service;

import com.astrohealth.model.Diagnosis;
import com.astrohealth.model.Severity;
import com.astrohealth.model.VitalSigns;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Kural tabanlı otomatik değerlendirme. Vital değerleri ve bölgesel cilt sıcaklığını
 * birlikte yorumlayıp en önemli bulguyu ve önerilen adımları üretir.
 *
 * Not: Kurallar eğitim amaçlı basitleştirilmiştir; gerçek tıbbi karar aracı değildir.
 */
public final class Diagnostics {

    private Diagnostics() {}

    /** Tek bir bulgu. priority küçükse daha önemli (aynı ciddiyette sıralama için). */
    private record Finding(Severity severity, int priority, String headline, String findings, List<String> actions) {}

    public static Diagnosis assess(VitalSigns v, Map<String, Double> thermal) {
        List<Finding> found = new ArrayList<>();
        double extremities = avg(thermal, "handL", "handR", "footL", "footR");
        boolean coldExtremities = extremities > 0 && extremities < 29.0;

        // 1. Oksijen düşüklüğü
        if (v.spo2() < 94) {
            StringBuilder f = new StringBuilder(fmt("Blood oxygen is %.1f%%", v.spo2()));
            if (v.respirationRate() > 22) f.append(fmt(", breathing is fast (%.0f/min)", v.respirationRate()));
            if (coldExtremities) f.append(fmt(", hands and feet are cold (%.1f °C)", extremities));
            if (v.heartRate() > 100) f.append(fmt(", heart rate is up (%.0f bpm)", v.heartRate()));
            found.add(new Finding(v.spo2() <= 90 ? Severity.CRITICAL : Severity.WARNING, 1, "Signs of hypoxia", f + ".",
                    List.of("Give supplemental oxygen now", "Check cabin O₂ and CO₂ levels",
                            "No spacewalk until oxygen is back above 94%")));
        }
        // 2. Ateş
        if (v.bodyTemp() > 37.8) {
            String f = fmt("Body temperature is %.1f °C", v.bodyTemp())
                    + (avg(thermal, "head", "torso") > 35.8 ? ", head and torso are hot" : "") + ".";
            found.add(new Finding(v.bodyTemp() >= 39 ? Severity.CRITICAL : Severity.WARNING, 2, "Fever, possible infection", f,
                    List.of("Rest and extra fluids", "Recheck temperature in 30 minutes",
                            "Keep apart from the rest of the crew until the cause is known")));
        }
        // 3. Vücut ısısı düşük
        if (v.bodyTemp() < 35.5) {
            found.add(new Finding(v.bodyTemp() <= 35 ? Severity.CRITICAL : Severity.WARNING, 2, "Low body temperature",
                    fmt("Body temperature is %.1f °C.", v.bodyTemp()),
                    List.of("Warm the astronaut with thermal garments", "Check suit and cabin temperature control")));
        }
        // 4. Akut stres / panik
        if (v.stressLevel() > 75) {
            String f = fmt("Stress index is %.0f/100", v.stressLevel())
                    + (v.heartRate() > 100 ? fmt(", heart rate %.0f bpm", v.heartRate()) : "")
                    + (v.respirationRate() > 22 ? fmt(", breathing %.0f/min", v.respirationRate()) : "")
                    + (coldExtremities ? ", hands and feet are cold" : "") + ".";
            found.add(new Finding(v.stressLevel() >= 90 ? Severity.CRITICAL : Severity.WARNING, 3, "Acute stress reaction", f,
                    List.of("Pause the current task", "Start guided slow breathing", "Arrange a private call with the flight surgeon")));
        }
        // 5. Kalp hızı
        if (v.heartRate() > 110 && v.stressLevel() <= 75 && v.spo2() >= 94 && v.bodyTemp() <= 37.8) {
            found.add(new Finding(v.heartRate() >= 140 ? Severity.CRITICAL : Severity.WARNING, 4, "Fast heart rate (tachycardia)",
                    fmt("Heart rate is %.0f bpm with no fever, stress or low oxygen to explain it.", v.heartRate()),
                    List.of("Stop physical activity and rest", "Record a full ECG", "Report to the flight surgeon")));
        }
        if (v.heartRate() < 50) {
            found.add(new Finding(v.heartRate() <= 40 ? Severity.CRITICAL : Severity.WARNING, 4, "Slow heart rate (bradycardia)",
                    fmt("Heart rate is %.0f bpm.", v.heartRate()),
                    List.of("Check responsiveness", "Record a full ECG", "Report to the flight surgeon")));
        }
        // 6. Tansiyon
        if (v.systolic() > 140) {
            found.add(new Finding(v.systolic() >= 170 ? Severity.CRITICAL : Severity.WARNING, 5, "High blood pressure",
                    fmt("Blood pressure is %.0f/%.0f mmHg.", v.systolic(), v.diastolic()),
                    List.of("Rest for 10 minutes and measure again", "Review salt and fluid intake")));
        }
        // 7. Radyasyon
        if (v.radiationDose() > 50) {
            found.add(new Finding(v.radiationDose() >= 100 ? Severity.CRITICAL : Severity.WARNING, 3, "High radiation dose",
                    fmt("Cumulative dose is %.1f mSv.", v.radiationDose()),
                    List.of("Move to the radiation shelter", "No spacewalks", "Plan lower-exposure duties for the rest of the mission")));
        }
        // 8. Uyku
        if (v.sleepHours() < 5) {
            found.add(new Finding(Severity.WARNING, 7, "Not enough sleep",
                    fmt("Slept %.1f hours in the last 24 hours.", v.sleepHours()),
                    List.of("Schedule a rest period", "Avoid safety-critical tasks today")));
        }

        if (found.isEmpty()) {
            return new Diagnosis(Severity.NORMAL, "No health concerns",
                    "All readings are within their normal range.", List.of(), List.of());
        }
        found.sort(Comparator.comparing((Finding f) -> -f.severity().ordinal()).thenComparingInt(Finding::priority));
        Finding main = found.get(0);
        List<String> notes = found.stream().skip(1).map(Finding::headline).toList();
        return new Diagnosis(main.severity(), main.headline(), main.findings(), main.actions(), notes);
    }

    private static double avg(Map<String, Double> m, String... keys) {
        if (m == null) return 0;
        double sum = 0; int n = 0;
        for (String k : keys) { Double v = m.get(k); if (v != null) { sum += v; n++; } }
        return n == 0 ? 0 : sum / n;
    }

    private static String fmt(String pattern, Object... args) { return String.format(Locale.US, pattern, args); }
}
