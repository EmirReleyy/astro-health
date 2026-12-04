package com.astrohealth.service;

import com.astrohealth.model.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Sensör verisini simüle eder, eşik değerleri kontrol eder ve uyarı üretir.
 * Gerçek sistemde bu sınıf giyilebilir sensörlerden (biyomedikal tişört, akıllı saat vb.)
 * gelen telemetriyi işleyecektir.
 */
@Service
public class HealthMonitorService {

    public static final List<String> SCENARIOS =
            List.of("TACHYCARDIA", "HYPOXIA", "FEVER", "SOLAR_FLARE", "PANIC");

    private final Map<String, Astronaut> crew = new LinkedHashMap<>();
    private final Map<String, double[]> state = new ConcurrentHashMap<>();
    private final List<Alert> alerts = new CopyOnWriteArrayList<>();
    private final AtomicLong alertSeq = new AtomicLong(1);
    private final Random rnd = new Random();
    private final Instant missionStart = Instant.now().minus(Duration.ofDays(47).plusHours(6));

    // Bölgesel cilt sıcaklığı (ısı haritası)
    private static final String[] REGIONS = {"head", "torso", "armL", "armR", "handL", "handR", "legL", "legR", "footL", "footR", "heart"};
    /** Çekirdek sıcaklığa göre normal fark (cilt, çekirdekten soğuktur; uçlar en soğuk; kalp bölgesi en sıcak). */
    private static final double[] REGION_OFFSET = {-2.2, -1.8, -3.6, -3.6, -5.5, -5.5, -4.2, -4.2, -7.0, -7.0, 0.3};
    /** Stres / oksijen düşüklüğünde damar daralmasının bölgeye etkisi (0 = yok, 1 = tam). */
    private static final double[] REGION_VASO = {0, 0, .4, .4, 1, 1, .5, .5, 1, 1, 0};
    private final Map<String, double[]> thermalState = new ConcurrentHashMap<>();
    private final Map<String, double[]> thermalBias = new ConcurrentHashMap<>();

    // Kabin ortamı
    // Uzay hava durumu (NASA DONKI) etkileri
    private volatile double radiationMultiplier = 1.0;
    private volatile boolean shelter = false;
    private volatile int flareTicksLeft = 0;
    private volatile double flareDosePerTick = 0;
    private volatile String activeEvent = null;
    private static final int FLARE_TICKS = 20;

    private double cabinO2 = 21.0, cabinCo2 = 0.30, cabinTemp = 22.5, cabinPressure = 101.3;

    // state dizisindeki indeksler
    private static final int HR = 0, SPO2 = 1, TEMP = 2, SYS = 3, DIA = 4, RESP = 5, RAD = 6, STRESS = 7, SLEEP = 8;
    // Normal (bazal) değerler
    private static final double[] BASE = {72, 98, 36.8, 118, 76, 15, 0, 30, 7};
    private static final double[] NOISE = {2.0, 0.3, 0.05, 2.0, 1.5, 0.5, 0, 2.0, 0};

    public HealthMonitorService(@Value("${astro.history.size:90}") int historySize) {
        add(new Astronaut("AST-01", "Deniz Yıldırım", "Commander", "Türkiye", 45, "A+", "👨‍🚀", historySize), 25);
        add(new Astronaut("AST-02", "Elena Petrova", "Flight Engineer", "Russia", 38, "0+", "👩‍🚀", historySize), 31);
        add(new Astronaut("AST-03", "James Carter", "Mission Specialist", "USA", 41, "B-", "👨‍🚀", historySize), 28);
        add(new Astronaut("AST-04", "Yuki Tanaka", "Science Officer / Physician", "Japan", 35, "AB+", "👩‍🚀", historySize), 22);
        // Grafikler boş açılmasın diye başlangıç geçmişi üret
        for (int i = 0; i < historySize; i++) tick(false);
    }

    private void add(Astronaut a, double startRadiation) {
        crew.put(a.getId(), a);
        double[] s = BASE.clone();
        s[RAD] = startRadiation;
        s[SLEEP] = 6 + rnd.nextDouble() * 2;
        state.put(a.getId(), s);
    }

    @Scheduled(fixedRateString = "${astro.simulation.interval-ms:2000}")
    public void scheduledTick() {
        tick(true);
    }

    private synchronized void tick(boolean raiseAlerts) {
        Instant now = Instant.now();
        boolean flareActive = flareTicksLeft > 0;
        double shield = shelter ? 0.25 : 1.0; // sığınak dozu ~%75 azaltır
        for (Astronaut a : crew.values()) {
            double[] s = state.get(a.getId());
            double[] target = targetFor(a.getActiveScenario());
            if (flareActive) target[STRESS] = Math.max(target[STRESS], shelter ? 50 : 70);

            for (int i = 0; i < s.length; i++) {
                if (i == RAD || i == SLEEP) continue;
                // ortalamaya dönüş + gürültü (rastgele yürüyüş)
                s[i] += (target[i] - s[i]) * 0.15 + rnd.nextGaussian() * NOISE[i];
            }
            // Radyasyon kümülatif artar (ISS'te ~0.5-1 mSv/gün, burada hızlandırılmış)
            double radRate = "SOLAR_FLARE".equals(a.getActiveScenario()) ? 0.8 : 0.002 * radiationMultiplier;
            if (flareActive) radRate += flareDosePerTick;
            s[RAD] += radRate * (0.5 + rnd.nextDouble()) * shield;
            s[SPO2] = clamp(s[SPO2], 70, 100);
            s[STRESS] = clamp(s[STRESS], 0, 100);

            VitalSigns v = new VitalSigns(now, r(s[HR], 0), r(s[SPO2], 1), r(s[TEMP], 2),
                    r(s[SYS], 0), r(s[DIA], 0), r(s[RESP], 0), r(s[RAD], 2), r(s[STRESS], 0), r(s[SLEEP], 1));
            a.addReading(v);
            a.setThermal(updateThermal(a.getId(), s));
            a.setDiagnosis(Diagnostics.assess(v, a.getThermal()));
            a.setStatus(evaluate(a, v, raiseAlerts));
        }
        if (flareActive && --flareTicksLeft == 0) activeEvent = null;
        // kabin ortamı küçük dalgalanmalar
        cabinO2 = clamp(cabinO2 + rnd.nextGaussian() * 0.03, 20.5, 21.5);
        cabinCo2 = clamp(cabinCo2 + rnd.nextGaussian() * 0.01, 0.2, 0.5);
        cabinTemp = clamp(cabinTemp + rnd.nextGaussian() * 0.05, 21, 24);
        cabinPressure = clamp(cabinPressure + rnd.nextGaussian() * 0.05, 100.5, 102);
    }

    /**
     * Bölgesel cilt sıcaklıklarını günceller. Ateşte baş ve gövde ısınır;
     * stres ve oksijen düşüklüğünde eller ve ayaklar soğur (damar daralması).
     */
    private Map<String, Double> updateThermal(String id, double[] s) {
        double[] bias = thermalBias.computeIfAbsent(id, k -> {
            double[] b = new double[REGIONS.length];
            for (int i = 0; i < b.length; i++) b[i] = rnd.nextGaussian() * 0.35;
            return b;
        });
        double vaso = Math.max(0, (s[STRESS] - 40) / 60.0) * 2.5 + Math.max(0, 94 - s[SPO2]) * 0.35;
        double fever = Math.max(0, s[TEMP] - 37.5);
        double[] th = thermalState.computeIfAbsent(id, k -> {
            double[] t = new double[REGIONS.length];
            for (int i = 0; i < t.length; i++) t[i] = s[TEMP] + REGION_OFFSET[i] + bias[i];
            return t;
        });
        Map<String, Double> out = new LinkedHashMap<>();
        for (int i = 0; i < REGIONS.length; i++) {
            double target = s[TEMP] + REGION_OFFSET[i] + bias[i] - vaso * REGION_VASO[i] + (i < 2 || i == 10 ? fever * 0.6 : 0);
            th[i] += (target - th[i]) * 0.2 + rnd.nextGaussian() * 0.05;
            out.put(REGIONS[i], r(th[i], 1));
        }
        return out;
    }

    /** Aktif senaryoya göre vital değerlerin gideceği hedef. */
    private double[] targetFor(String scenario) {
        double[] t = BASE.clone();
        if (scenario == null) return t;
        switch (scenario) {
            case "TACHYCARDIA" -> { t[HR] = 150; t[SYS] = 150; t[STRESS] = 70; }
            case "HYPOXIA" -> { t[SPO2] = 86; t[HR] = 105; t[RESP] = 26; }
            case "FEVER" -> { t[TEMP] = 39.4; t[HR] = 100; t[RESP] = 20; }
            case "SOLAR_FLARE" -> { t[STRESS] = 65; }
            case "PANIC" -> { t[HR] = 125; t[RESP] = 28; t[STRESS] = 95; t[SYS] = 145; }
            default -> { }
        }
        return t;
    }

    /** Eşik kontrolü: en yüksek seviyeyi döndürür, gerekirse uyarı oluşturur. */
    private Severity evaluate(Astronaut a, VitalSigns v, boolean raise) {
        Severity worst = Severity.NORMAL;
        worst = max(worst, check(a, raise, "Heart rate", v.heartRate(), 50, 110, 40, 140, "bpm"));
        worst = max(worst, checkLow(a, raise, "Blood oxygen", v.spo2(), 94, 90, "%"));
        worst = max(worst, check(a, raise, "Body temperature", v.bodyTemp(), 35.5, 37.8, 35.0, 39.0, "°C"));
        worst = max(worst, check(a, raise, "Systolic blood pressure", v.systolic(), 90, 140, 80, 170, "mmHg"));
        worst = max(worst, check(a, raise, "Respiration rate", v.respirationRate(), 10, 22, 8, 30, "/min"));
        worst = max(worst, checkHigh(a, raise, "Radiation dose", v.radiationDose(), 50, 100, "mSv"));
        worst = max(worst, checkHigh(a, raise, "Stress", v.stressLevel(), 75, 90, ""));
        return worst;
    }

    private Severity check(Astronaut a, boolean raise, String metric, double val,
                           double warnLow, double warnHigh, double critLow, double critHigh, String unit) {
        Severity s = Severity.NORMAL;
        String dir = val > warnHigh ? "high" : "low";
        if (val <= critLow || val >= critHigh) s = Severity.CRITICAL;
        else if (val < warnLow || val > warnHigh) s = Severity.WARNING;
        if (raise && s != Severity.NORMAL) raiseAlert(a, metric, s, metric + " " + dir + ": " + val + " " + unit);
        return s;
    }

    private Severity checkLow(Astronaut a, boolean raise, String metric, double val, double warn, double crit, String unit) {
        Severity s = val <= crit ? Severity.CRITICAL : val < warn ? Severity.WARNING : Severity.NORMAL;
        if (raise && s != Severity.NORMAL) raiseAlert(a, metric, s, metric + " low: " + val + " " + unit);
        return s;
    }

    private Severity checkHigh(Astronaut a, boolean raise, String metric, double val, double warn, double crit, String unit) {
        Severity s = val >= crit ? Severity.CRITICAL : val > warn ? Severity.WARNING : Severity.NORMAL;
        if (raise && s != Severity.NORMAL) raiseAlert(a, metric, s, metric + " high: " + val + " " + unit);
        return s;
    }

    /** Aynı metrik için 30 sn içinde onaylanmamış uyarı varsa tekrar oluşturma. */
    private void raiseAlert(Astronaut a, String metric, Severity sev, String msg) {
        Instant cutoff = Instant.now().minusSeconds(30);
        boolean dup = alerts.stream().anyMatch(al -> al.getAstronautId().equals(a.getId())
                && al.getMetric().equals(metric) && al.getSeverity() == sev
                && !al.isAcknowledged() && al.getTimestamp().isAfter(cutoff));
        if (dup) return;
        alerts.add(0, new Alert(alertSeq.getAndIncrement(), a.getId(), a.getName(), metric, msg, sev));
        while (alerts.size() > 100) alerts.remove(alerts.size() - 1);
    }

    // ---------- Public API ----------

    public Collection<Astronaut> getCrew() { return crew.values(); }

    public Optional<Astronaut> getAstronaut(String id) { return Optional.ofNullable(crew.get(id)); }

    public List<Alert> getAlerts(boolean onlyActive) {
        return onlyActive ? alerts.stream().filter(a -> !a.isAcknowledged()).toList() : List.copyOf(alerts);
    }

    public boolean acknowledge(long alertId) {
        return alerts.stream().filter(a -> a.getId() == alertId).findFirst()
                .map(a -> { a.acknowledge(); return true; }).orElse(false);
    }

    public void acknowledgeAll() { alerts.forEach(Alert::acknowledge); }

    /** Demo: bir astronot için acil durum senaryosu başlatır / temizler. */
    public boolean setScenario(String astronautId, String scenario) {
        Astronaut a = crew.get(astronautId);
        if (a == null) return false;
        if (scenario == null || scenario.equalsIgnoreCase("CLEAR")) {
            a.setActiveScenario(null);
            return true;
        }
        String sc = scenario.toUpperCase();
        if (!SCENARIOS.contains(sc)) return false;
        a.setActiveScenario(sc);
        return true;
    }

    public void setRadiationMultiplier(double m) { this.radiationMultiplier = m; }

    /** NASA verisindeki bir güneş patlamasının etkisini ~40 sn boyunca tüm mürettebata uygular. */
    public synchronized void triggerFlare(String classType, double totalDoseMsv) {
        flareDosePerTick = totalDoseMsv / FLARE_TICKS;
        flareTicksLeft = FLARE_TICKS;
        activeEvent = classType + "-class solar flare";
    }

    public void setShelter(boolean on) { this.shelter = on; }

    public MissionInfo getMissionInfo() {
        long seconds = Duration.between(missionStart, Instant.now()).getSeconds();
        long orbits = (long) (seconds / (92.7 * 60));
        Severity overall = crew.values().stream().map(Astronaut::getStatus)
                .reduce(Severity.NORMAL, HealthMonitorService::max);
        int active = (int) alerts.stream().filter(a -> !a.isAcknowledged()).count();
        return new MissionInfo("ARES-7", "Orion Deep Space Habitat", seconds / 86400 + 1,
                r(408 + rnd.nextGaussian() * 0.3, 1), r(27580 + rnd.nextGaussian() * 5, 0), orbits,
                r(cabinO2, 2), r(cabinCo2, 2), r(cabinTemp, 1), r(cabinPressure, 1),
                crew.size(), active, overall, shelter, activeEvent, radiationMultiplier);
    }

    // ---------- yardımcılar ----------
    private static Severity max(Severity a, Severity b) { return a.ordinal() >= b.ordinal() ? a : b; }
    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }
    private static double r(double v, int d) { double p = Math.pow(10, d); return Math.round(v * p) / p; }
}
