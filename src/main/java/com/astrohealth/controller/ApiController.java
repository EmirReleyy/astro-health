package com.astrohealth.controller;

import com.astrohealth.model.*;
import com.astrohealth.service.HealthMonitorService;
import com.astrohealth.service.SpaceWeatherService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Dashboard'un kullandığı REST API. */
@RestController
@RequestMapping("/api")
public class ApiController {

    private final HealthMonitorService service;
    private final SpaceWeatherService weather;


    public ApiController(HealthMonitorService service, SpaceWeatherService weather) {
        this.service = service;
        this.weather = weather;
    }

    // ---------- NASA DONKI uzay hava durumu ----------

    @GetMapping("/space-weather")
    public SpaceWeatherService.Report spaceWeather() { return weather.getReport(); }

    @PostMapping("/space-weather/refresh")
    public SpaceWeatherService.Report refreshWeather() { weather.refresh(); return weather.getReport(); }

    /** Gerçek bir NASA patlamasının etkisini mürettebat üzerinde simüle et. */
    @PostMapping("/space-weather/replay")
    public ResponseEntity<SpaceWeatherService.Flare> replay(@RequestParam String id) {
        return ResponseEntity.of(weather.replay(id));
    }

    /** Mürettebatı radyasyon sığınağına al / çıkar. */
    @PostMapping("/shelter")
    public Map<String, Boolean> shelter(@RequestParam boolean on) {
        service.setShelter(on);
        return Map.of("shelter", on);
    }

    @GetMapping("/mission")
    public MissionInfo mission() { return service.getMissionInfo(); }

    @GetMapping("/astronauts")
    public Collection<Astronaut> astronauts() { return service.getCrew(); }

    @GetMapping("/astronauts/{id}")
    public ResponseEntity<Astronaut> astronaut(@PathVariable String id) {
        return ResponseEntity.of(service.getAstronaut(id));
    }

    @GetMapping("/astronauts/{id}/history")
    public ResponseEntity<List<VitalSigns>> history(@PathVariable String id) {
        return service.getAstronaut(id).map(a -> ResponseEntity.ok(a.getHistory()))
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/alerts")
    public List<Alert> alerts(@RequestParam(defaultValue = "false") boolean active) {
        return service.getAlerts(active);
    }

    @PostMapping("/alerts/{id}/ack")
    public ResponseEntity<Void> ack(@PathVariable long id) {
        return service.acknowledge(id) ? ResponseEntity.ok().build() : ResponseEntity.notFound().build();
    }

    @PostMapping("/alerts/ack-all")
    public void ackAll() { service.acknowledgeAll(); }

    @GetMapping("/scenarios")
    public List<String> scenarios() { return HealthMonitorService.SCENARIOS; }

    /** Demo için acil durum simülasyonu: scenario=TACHYCARDIA|HYPOXIA|FEVER|SOLAR_FLARE|PANIC|CLEAR */
    @PostMapping("/astronauts/{id}/scenario")
    public ResponseEntity<Map<String, String>> scenario(@PathVariable String id, @RequestParam String scenario) {
        return service.setScenario(id, scenario)
                ? ResponseEntity.ok(Map.of("astronaut", id, "scenario", scenario))
                : ResponseEntity.badRequest().build();
    }
}
