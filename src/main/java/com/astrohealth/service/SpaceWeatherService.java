package com.astrohealth.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * NASA DONKI (Space Weather Database Of Notifications, Knowledge, Information) verisini çeker.
 *  - FLR: Güneş patlamaları (Solar Flare)
 *  - GST: Jeomanyetik fırtınalar (Kp indeksi)
 *  - SEP: Güneş enerjik parçacık olayları -> astronotlar için asıl radyasyon tehlikesi
 *
 * Bu verilerden bir "radyasyon risk seviyesi" hesaplanır ve sağlık simülasyonundaki
 * radyasyon dozu artış hızına yansıtılır.
 *
 * API anahtarı gerekmez: https://kauai.ccmc.gsfc.nasa.gov/DONKI/WS/get/FLR?startDate=...&endDate=...
 * (Aynı veri api.nasa.gov/DONKI/... üzerinden de DEMO_KEY ile alınabilir.)
 */
@Service
public class SpaceWeatherService {

    public enum RiskLevel { LOW, MODERATE, HIGH, SEVERE }

    public record Flare(String id, String classType, Instant peakTime, String sourceLocation, String link) {}
    public record Storm(String id, Instant startTime, double maxKp, String link) {}
    public record Sep(String id, Instant eventTime, String instrument, String link) {}

    public record Report(
            String source,           // "NASA DONKI" ya da "Örnek veri (çevrimdışı)"
            boolean live,
            Instant fetchedAt,
            RiskLevel riskLevel,
            int riskScore,
            double doseMultiplier,
            String summary,
            String recommendation,
            double maxKp7d,
            int sepCount7d,
            int flareCount30d,
            String strongestFlare30d,
            List<Flare> flares,
            List<Storm> storms,
            List<Sep> seps
    ) {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE;

    private final HealthMonitorService health;
    private final String baseUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final ObjectMapper json = new ObjectMapper();

    private volatile Report report;
    private volatile int preferred = 0;
    private final String apiKey;

    public SpaceWeatherService(HealthMonitorService health,
                               @Value("${nasa.donki.base-url:https://kauai.ccmc.gsfc.nasa.gov/DONKI/WS/get}") String baseUrl,
                               @Value("${nasa.api-key:DEMO_KEY}") String apiKey) {
        this.health = health;
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.report = build(sampleFlares(), sampleStorms(), sampleSeps(), false); // ilk açılışta boş kalmasın
    }

    /** Her 15 dakikada bir NASA'dan güncel veri çek. */
    @Scheduled(initialDelay = 0, fixedRateString = "${nasa.donki.refresh-ms:900000}")
    public void refresh() {
        try {
            LocalDate end = LocalDate.now(ZoneOffset.UTC);
            LocalDate start = end.minusDays(30);
            String q = "?startDate=" + DAY.format(start) + "&endDate=" + DAY.format(end);

            List<Flare> flares = parseFlares(get("/FLR" + q));
            List<Storm> storms = parseStorms(get("/GST" + q));
            List<Sep> seps = parseSeps(get("/SEP" + q));
            report = build(flares, storms, seps, true);
        } catch (Exception e) {
            System.err.println("[SpaceWeather] NASA DONKI'ye ulaşılamadı, örnek veri kullanılıyor: " + e);
            if (!report.live()) report = build(sampleFlares(), sampleStorms(), sampleSeps(), false);
        }
        health.setRadiationMultiplier(report.doseMultiplier());
    }

    public Report getReport() { return report; }

    /** Bir NASA güneş patlamasını mürettebat üzerinde "yeniden oynat". */
    public Optional<Flare> replay(String flareId) {
        Optional<Flare> f = report.flares().stream().filter(x -> x.id().equals(flareId)).findFirst();
        f.ifPresent(x -> health.triggerFlare(x.classType(), flareDose(x.classType())));
        return f;
    }

    // ---------------- HTTP + JSON ----------------

    /** Önce CCMC sunucusunu, ulaşılamazsa api.nasa.gov'u dener; çalışan kaynak bir sonraki sefer ilk denenir. */
    private JsonNode get(String path) throws Exception {
        String[][] sources = {{baseUrl, ""}, {"https://api.nasa.gov/DONKI", "&api_key=" + apiKey}};
        Exception last = null;
        for (int i = 0; i < sources.length; i++) {
            String[] src = sources[(preferred + i) % sources.length];
            try {
                JsonNode n = fetch(src[0] + path + src[1]);
                preferred = (preferred + i) % sources.length;
                return n;
            } catch (Exception e) {
                last = e;
            }
        }
        throw last;
    }

    private JsonNode fetch(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(15)).header("Accept", "application/json").GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode() + " " + URI.create(url).getHost());
        String body = res.body() == null ? "" : res.body().trim();
        return body.isEmpty() ? json.createArrayNode() : json.readTree(body); // olay yoksa boş cevap dönebilir
    }

    /** NASA'ya ulaşılamadıysa dakikada bir yeniden dene. */
    @Scheduled(initialDelay = 60000, fixedDelay = 60000)
    public void retryIfOffline() {
        if (!report.live()) refresh();
    }

    List<Flare> parseFlares(JsonNode arr) {
        List<Flare> out = new ArrayList<>();
        for (JsonNode n : arr) {
            Instant t = time(n.path("peakTime").asText(n.path("beginTime").asText()));
            if (t == null) continue;
            out.add(new Flare(n.path("flrID").asText(), n.path("classType").asText("?"), t,
                    n.path("sourceLocation").asText(""), n.path("link").asText("")));
        }
        out.sort(Comparator.comparing(Flare::peakTime).reversed());
        return out;
    }

    List<Storm> parseStorms(JsonNode arr) {
        List<Storm> out = new ArrayList<>();
        for (JsonNode n : arr) {
            Instant t = time(n.path("startTime").asText());
            if (t == null) continue;
            double kp = 0;
            for (JsonNode k : n.path("allKpIndex")) kp = Math.max(kp, k.path("kpIndex").asDouble());
            out.add(new Storm(n.path("gstID").asText(), t, kp, n.path("link").asText("")));
        }
        out.sort(Comparator.comparing(Storm::startTime).reversed());
        return out;
    }

    List<Sep> parseSeps(JsonNode arr) {
        List<Sep> out = new ArrayList<>();
        for (JsonNode n : arr) {
            Instant t = time(n.path("eventTime").asText());
            if (t == null) continue;
            String inst = n.path("instruments").path(0).path("displayName").asText("");
            out.add(new Sep(n.path("sepID").asText(), t, inst, n.path("link").asText("")));
        }
        out.sort(Comparator.comparing(Sep::eventTime).reversed());
        return out;
    }

    /** DONKI zamanları "2026-04-23T04:35Z" biçimindedir (saniyesiz). */
    private static Instant time(String s) {
        if (s == null || s.isBlank()) return null;
        try { return OffsetDateTime.parse(s).toInstant(); } // saniye kısmı opsiyonel
        catch (Exception e) { return null; }
    }

    // ---------------- Risk hesabı ----------------

    /** Patlama sınıfını W/m² cinsinden X-ışını akısına çevirir: X1 = 1e-4, M1 = 1e-5 ... */
    static double flux(String cls) {
        if (cls == null || cls.isEmpty()) return 0;
        double base = switch (Character.toUpperCase(cls.charAt(0))) {
            case 'X' -> 1e-4; case 'M' -> 1e-5; case 'C' -> 1e-6; case 'B' -> 1e-7; case 'A' -> 1e-8; default -> 0;
        };
        double mag = 1;
        try { mag = Double.parseDouble(cls.substring(1)); } catch (Exception ignored) { }
        return base * mag;
    }

    /** Simülasyonda bu patlamanın mürettebata ekleyeceği doz (mSv) — eğitim amaçlı ölçeklenmiş. */
    static double flareDose(String cls) {
        double f = flux(cls);
        if (f >= 1e-4) return 15 * f / 1e-4;     // X sınıfı: X1 ≈ 15 mSv, X5 ≈ 75 mSv
        if (f >= 1e-5) return 2 * f / 1e-5;      // M sınıfı: M1 ≈ 2 mSv
        return 0.3;                               // C ve altı: önemsiz
    }

    private Report build(List<Flare> flares, List<Storm> storms, List<Sep> seps, boolean live) {
        Instant now = Instant.now();
        Instant d3 = now.minus(Duration.ofDays(3)), d7 = now.minus(Duration.ofDays(7));

        int sep7 = (int) seps.stream().filter(s -> s.eventTime().isAfter(d7)).count();
        double maxKp7 = storms.stream().filter(s -> s.startTime().isAfter(d7)).mapToDouble(Storm::maxKp).max().orElse(0);
        Flare strongest3 = flares.stream().filter(f -> f.peakTime().isAfter(d3))
                .max(Comparator.comparingDouble(f -> flux(f.classType()))).orElse(null);
        Flare strongest30 = flares.stream().max(Comparator.comparingDouble(f -> flux(f.classType()))).orElse(null);

        int score = Math.min(sep7, 2) * 3;
        if (strongest3 != null) {
            double f = flux(strongest3.classType());
            score += f >= 1e-4 ? 3 : f >= 5e-5 ? 2 : f >= 1e-5 ? 1 : 0;
        }
        score += maxKp7 >= 8 ? 3 : maxKp7 >= 7 ? 2 : maxKp7 >= 5 ? 1 : 0;

        RiskLevel level = score >= 6 ? RiskLevel.SEVERE : score >= 4 ? RiskLevel.HIGH : score >= 2 ? RiskLevel.MODERATE : RiskLevel.LOW;
        double mult = switch (level) { case LOW -> 1; case MODERATE -> 2; case HIGH -> 4; case SEVERE -> 8; };

        String summary = String.format("%d SEP event(s) in the last 7 days, peak Kp %.1f; strongest flare of the last 3 days: %s.",
                sep7, maxKp7, strongest3 == null ? "none" : strongest3.classType());
        String rec = switch (level) {
            case LOW -> "Normal operations. Spacewalks can go ahead as planned.";
            case MODERATE -> "Watch the dosimeters closely. Reconsider long spacewalks.";
            case HIGH -> "Postpone spacewalks. Crew should stay close to the shielded module.";
            case SEVERE -> "All crew must move to the radiation shelter immediately.";
        };

        return new Report(live ? "NASA DONKI" : "Sample data (offline)", live, now, level, score, mult,
                summary, rec, maxKp7, sep7, flares.size(),
                strongest30 == null ? "—" : strongest30.classType(),
                flares.stream().limit(12).toList(), storms.stream().limit(6).toList(), seps.stream().limit(6).toList());
    }

    // ---------------- İnternet yoksa kullanılacak örnek veri ----------------

    private static Instant ago(double days) { return Instant.now().minusSeconds((long) (days * 86400)); }

    private static List<Flare> sampleFlares() {
        return List.of(
                new Flare("SAMPLE-FLR-1", "M2.4", ago(0.6), "N14W22", ""),
                new Flare("SAMPLE-FLR-2", "X1.3", ago(2.1), "S08W56", ""),
                new Flare("SAMPLE-FLR-3", "M5.1", ago(4.3), "N16E40", ""),
                new Flare("SAMPLE-FLR-4", "C8.7", ago(6.0), "S05E40", ""),
                new Flare("SAMPLE-FLR-5", "M1.2", ago(9.5), "N03E05", ""));
    }
    private static List<Storm> sampleStorms() { return List.of(new Storm("SAMPLE-GST-1", ago(1.5), 6.33, "")); }
    private static List<Sep> sampleSeps() { return List.of(new Sep("SAMPLE-SEP-1", ago(9.2), "GOES-P: SEISS >10 MeV", "")); }
}
