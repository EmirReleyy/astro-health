package com.astrohealth.model;

import java.util.List;

/**
 * Otomatik değerlendirme: ölçümlerden çıkarılan en önemli bulgu ve yapılması önerilenler.
 *
 * @param severity Bulgunun ciddiyeti
 * @param headline Kısa başlık (ör. "Signs of hypoxia")
 * @param findings Bu sonuca götüren ölçümler, tek cümle
 * @param actions  Önerilen adımlar, öncelik sırasıyla
 * @param notes    Aynı anda görülen diğer (daha az önemli) bulguların başlıkları
 */
public record Diagnosis(Severity severity, String headline, String findings, List<String> actions, List<String> notes) {}
