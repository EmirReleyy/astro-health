# 🧑‍🚀 AstroHealth — Astronot Sağlık İzleme Sistemi

**Create Health Monitoring Software for Astronauts on Space Missions**

Uzay görevindeki mürettebatın vital değerlerini (nabız, SpO₂, vücut sıcaklığı, tansiyon, solunum,
radyasyon dozu, stres, uyku) gerçek zamanlı izleyen, eşik değerleri aşıldığında uyarı üreten
Java Spring Boot web uygulaması.

## Özellikler

- **NASA açık verisi (DONKI)**: son 30 günün gerçek güneş patlamaları (FLR), jeomanyetik fırtınaları (GST)
  ve güneş enerjik parçacık olayları (SEP) çekilir, bunlardan **radyasyon risk seviyesi** hesaplanır
  (Düşük / Orta / Yüksek / Şiddetli). Risk, mürettebatın radyasyon dozu artış hızını (1×–8×) belirler.

- **Canlı dashboard**: 2 saniyede bir güncellenen mürettebat durumu
- **8 vital değer** ve her biri için normal / uyarı / kritik seviyeleri
- **Animasyonlu EKG**: seçili astronotun nabzına göre atar, anormalde kırmızıya döner
- **Trend grafikleri**: nabız, SpO₂, sıcaklık, tansiyon (normal aralık bandıyla)
- **Uyarı sistemi**: otomatik uyarılar, tekrarları engelleme, tek tek / toplu onaylama
- **Acil durum senaryoları**: Taşikardi, Oksijen düşüklüğü, Yüksek ateş, Radyasyon, Panik atak
- **Mürettebat sahnesi**: hologram (teknik çizim) tarzında dört astronot. Seçili olan önde, diğer üçü arkada;
  tıklanan öne gelir. Kritik durumdaki astronot kırmızı parlar. İki yanda dört büyük vital kartı
- **Isı haritası**: her astronotun başı, gövdesi, kolları, elleri, bacakları ve ayakları cilt sıcaklığına göre
  renklenir (mavi soğuk, kırmızı sıcak). Ateşte baş ve gövde ısınır; stres ve oksijen düşüklüğünde
  eller ve ayaklar soğur. Değerler `GET /api/astronauts` cevabındaki `thermal` alanından gelir
- **Uzuv inceleme**: seçili astronotun başına, gövdesine, koluna, eline, bacağına ya da ayağına tıklayınca
  o bölge solda büyütülür; cilt sıcaklığı, o bölge için tipik değer, diğer tarafla farkı, tahmini kan akışı
  ve bölgeyle ilgili ölçümler (ör. elde parmak sensöründen oksijen) gösterilir
- **Otomatik değerlendirme**: vital değerler ve bölgesel cilt sıcaklığı birlikte yorumlanır;
  en önemli bulgu ("Signs of hypoxia" gibi), gerekçesi ve önerilen adımlar gösterilir (`Diagnostics.java`)
- **Mürettebat karşılaştırması**: dört astronotun tüm değerleri tek tabloda, en riskli olan en üstte.
  Satıra tıklayınca o astronot açılır
- **Görev kontrol teması**: koyu, sade paneller, büyük rakamlar, *IBM Plex Sans* ve *Barlow Semi Condensed*
- **Üç bölüm**: Health, Crew, Alerts (arayüz İngilizce). Telefonda da düzgün görünür

## Gereksinimler

- **JDK 17+** (`java -version` ile kontrol et)
- **Maven 3.8+** (`mvn -version`) — ya da VS Code'un Maven eklentisi
- VS Code eklentileri: **Extension Pack for Java** ve **Spring Boot Extension Pack**

## Çalıştırma

**Terminalden:**
```bash
cd astro-health
mvn spring-boot:run
```
Sonra tarayıcıda aç: **http://localhost:8080**

**VS Code'dan:** Klasörü aç → `AstroHealthApplication.java` → `main` metodunun üstündeki **Run**
(ya da F5, `.vscode/launch.json` hazır).

İlk çalıştırmada Maven bağımlılıkları indirir, 1–2 dakika sürebilir.

## Proje Yapısı

```
astro-health/
├── pom.xml
└── src/main/
    ├── java/com/astrohealth/
    │   ├── AstroHealthApplication.java      # Giriş noktası
    │   ├── model/
    │   │   ├── Astronaut.java               # Mürettebat üyesi + ölçüm geçmişi
    │   │   ├── VitalSigns.java              # Tek ölçüm (record)
    │   │   ├── Alert.java                   # Uyarı
    │   │   ├── MissionInfo.java             # Görev / kabin bilgisi (record)
    │   │   └── Severity.java                # NORMAL / WARNING / CRITICAL
    │   ├── service/
    │   │   ├── HealthMonitorService.java    # Sensör simülasyonu + eşik kontrolü
    │   │   └── SpaceWeatherService.java     # NASA DONKI istemcisi + risk hesabı
    │   └── controller/
    │       └── ApiController.java           # REST API
    └── resources/
        ├── application.properties
        └── static/                          # Web arayüzü
            ├── index.html
            ├── css/style.css
            ├── js/app.js
            └── img/astronaut.svg            # Astronot illüstrasyonu (özgün çizim)
```

## REST API

| Metot | Yol | Açıklama |
|---|---|---|
| GET  | `/api/mission` | Görev, kabin ve genel durum |
| GET  | `/api/astronauts` | Tüm mürettebat + son ölçümler |
| GET  | `/api/astronauts/{id}` | Tek astronot |
| GET  | `/api/astronauts/{id}/history` | Son 90 ölçüm |
| GET  | `/api/alerts?active=true` | Uyarılar (yalnız aktif olanlar için `active=true`) |
| POST | `/api/alerts/{id}/ack` | Uyarıyı onayla |
| POST | `/api/alerts/ack-all` | Tümünü onayla |
| GET  | `/api/space-weather` | NASA DONKI verisi + risk seviyesi |
| POST | `/api/space-weather/refresh` | NASA'dan hemen yeniden çek |
| POST | `/api/space-weather/replay?id={flrID}` | Gerçek bir patlamayı mürettebatta simüle et |
| POST | `/api/shelter?on=true` | Mürettebatı radyasyon sığınağına al / çıkar |
| GET  | `/api/scenarios` | Simülasyon senaryoları |
| POST | `/api/astronauts/{id}/scenario?scenario=HYPOXIA` | Senaryo başlat (`CLEAR` ile temizle) |

## NASA DONKI Entegrasyonu

Veri kaynağı: NASA'nın **DONKI** (Space Weather Database Of Notifications, Knowledge, Information)
veritabanı. API anahtarı gerekmez:

```
https://kauai.ccmc.gsfc.nasa.gov/DONKI/WS/get/FLR?startDate=2026-10-15&endDate=2026-11-14
https://kauai.ccmc.gsfc.nasa.gov/DONKI/WS/get/GST?...
https://kauai.ccmc.gsfc.nasa.gov/DONKI/WS/get/SEP?...
```

Veri 15 dakikada bir yenilenir. İnternet yoksa uygulama **örnek veriyle** çalışmaya devam eder
(panelde "Örnek veri (çevrimdışı)" yazar), böylece sunum sırasında bağlantı kopsa da demo bozulmaz.

**Risk puanı** (`SpaceWeatherService.build`):
- Son 7 günde her SEP olayı: +3 (en fazla +6). Astronotlar için asıl tehlike budur.
- Son 3 günün en güçlü patlaması: X → +3, M5+ → +2, M → +1
- Son 7 günün en yüksek Kp indeksi: ≥8 → +3, ≥7 → +2, ≥5 → +1
- 0–1 Düşük · 2–3 Orta · 4–5 Yüksek · 6+ Şiddetli

## Eşik Değerleri

| Metrik | Uyarı | Kritik |
|---|---|---|
| Nabız | < 50 veya > 110 bpm | ≤ 40 veya ≥ 140 bpm |
| SpO₂ | < %94 | ≤ %90 |
| Vücut sıcaklığı | < 35.5 veya > 37.8 °C | ≤ 35 veya ≥ 39 °C |
| Sistolik tansiyon | < 90 veya > 140 mmHg | ≤ 80 veya ≥ 170 mmHg |
| Solunum | < 10 veya > 22 /dk | ≤ 8 veya ≥ 30 /dk |
| Radyasyon (kümülatif) | > 50 mSv | ≥ 100 mSv |
| Stres indeksi | > 75 | ≥ 90 |

> Not: Eşikler eğitim amaçlı basitleştirilmiştir. Veriler sensörden değil simülasyondan gelir;
> gerçek sistemde `HealthMonitorService` giyilebilir sensör telemetrisini işler.

## Sunumda Demo Akışı (öneri)

1. Siteyi aç. Üstteki **Radiation risk (NASA)** değerinin NASA DONKI uzay hava verisinden hesaplandığını söyle.
2. Öndeki astronotun bir bölgesine tıkla (ör. el): solda o bölgenin yakın görünümü ve değerleri açılır.
3. **Demo scenario** menüsünden **Low oxygen (hypoxia)** seç. Oksijen düşer, eller soğur, otomatik değerlendirme
   "Signs of hypoxia" der ve önerilen adımları listeler.
4. **Crew** sekmesine geç: en riskli astronot en üstte. Satıra tıklayıp o astronota dön.
5. **Alerts** sekmesinde uyarıları onayla, senaryoyu **None** yap ve değerlerin normale dönüşünü göster.

Not: Uzay havası ekranı arayüzden kaldırıldı; `/api/space-weather`, `/api/space-weather/replay` ve `/api/shelter`
uç noktaları Java tarafında hâlâ duruyor.
