package com.urbanflow.trafficforecast.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "prediction")
public class Prediction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "sensor_id", nullable = false)
    private Long sensorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "model_type", length = 20, nullable = false)
    private ModelType modelType;

    @Column(name = "model_version", length = 50)
    private String modelVersion;

    @Column(name = "horizon_minutes", nullable = false)
    private int horizonMinutes;

    @Column(name = "reference_time", nullable = false)
    private Instant referenceTime;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "latency_ms")
    private Double latencyMs;

    @Column(name = "total_latency_ms")
    private Double totalLatencyMs;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 10, nullable = false)
    private PredictionStatus status;

    @Column(name = "error_code", length = 50)
    private String errorCode;

    @Column(name = "requested_by", length = 100, nullable = false)
    private String requestedBy;

    @OneToMany(mappedBy = "prediction", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("stepIndex ASC")
    private List<PredictedValue> values = new ArrayList<>();

    public Prediction() {
    }

    public void addPredictedValue(PredictedValue pv) {
        pv.setPrediction(this);
        this.values.add(pv);
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getSensorId() {
        return sensorId;
    }

    public void setSensorId(Long sensorId) {
        this.sensorId = sensorId;
    }

    public ModelType getModelType() {
        return modelType;
    }

    public void setModelType(ModelType modelType) {
        this.modelType = modelType;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public void setModelVersion(String modelVersion) {
        this.modelVersion = modelVersion;
    }

    public int getHorizonMinutes() {
        return horizonMinutes;
    }

    public void setHorizonMinutes(int horizonMinutes) {
        this.horizonMinutes = horizonMinutes;
    }

    public Instant getReferenceTime() {
        return referenceTime;
    }

    public void setReferenceTime(Instant referenceTime) {
        this.referenceTime = referenceTime;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public void setRequestedAt(Instant requestedAt) {
        this.requestedAt = requestedAt;
    }

    public Double getLatencyMs() {
        return latencyMs;
    }

    public void setLatencyMs(Double latencyMs) {
        this.latencyMs = latencyMs;
    }

    public Double getTotalLatencyMs() {
        return totalLatencyMs;
    }

    public void setTotalLatencyMs(Double totalLatencyMs) {
        this.totalLatencyMs = totalLatencyMs;
    }

    public PredictionStatus getStatus() {
        return status;
    }

    public void setStatus(PredictionStatus status) {
        this.status = status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public String getRequestedBy() {
        return requestedBy;
    }

    public void setRequestedBy(String requestedBy) {
        this.requestedBy = requestedBy;
    }

    public List<PredictedValue> getValues() {
        return values;
    }

    public void setValues(List<PredictedValue> values) {
        this.values = values;
    }
}
