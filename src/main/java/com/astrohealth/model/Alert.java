package com.astrohealth.model;

import java.time.Instant;

/** Eşik değer aşıldığında oluşturulan uyarı. */
public class Alert {
    private final long id;
    private final String astronautId;
    private final String astronautName;
    private final String metric;
    private final String message;
    private final Severity severity;
    private final Instant timestamp;
    private boolean acknowledged;

    public Alert(long id, String astronautId, String astronautName, String metric,
                 String message, Severity severity) {
        this.id = id;
        this.astronautId = astronautId;
        this.astronautName = astronautName;
        this.metric = metric;
        this.message = message;
        this.severity = severity;
        this.timestamp = Instant.now();
    }

    public long getId() { return id; }
    public String getAstronautId() { return astronautId; }
    public String getAstronautName() { return astronautName; }
    public String getMetric() { return metric; }
    public String getMessage() { return message; }
    public Severity getSeverity() { return severity; }
    public Instant getTimestamp() { return timestamp; }
    public boolean isAcknowledged() { return acknowledged; }
    public void acknowledge() { this.acknowledged = true; }
}
