package com.urbanflow.trafficdata.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "urbanflow.data")
public class DataProperties {

    private int stepMinutes = 5;
    private int defaultWindowSize = 48;
    private int maxWindowSize = 288;
    private double minSpeedExclusive = 0.0;
    private double maxSpeed = 100.0;
    private int maxStoredRejections = 1000;
    private int batchSize = 5000;

    public int getStepMinutes() {
        return stepMinutes;
    }

    public void setStepMinutes(int stepMinutes) {
        this.stepMinutes = stepMinutes;
    }

    public int getDefaultWindowSize() {
        return defaultWindowSize;
    }

    public void setDefaultWindowSize(int defaultWindowSize) {
        this.defaultWindowSize = defaultWindowSize;
    }

    public int getMaxWindowSize() {
        return maxWindowSize;
    }

    public void setMaxWindowSize(int maxWindowSize) {
        this.maxWindowSize = maxWindowSize;
    }

    public double getMinSpeedExclusive() {
        return minSpeedExclusive;
    }

    public void setMinSpeedExclusive(double minSpeedExclusive) {
        this.minSpeedExclusive = minSpeedExclusive;
    }

    public double getMaxSpeed() {
        return maxSpeed;
    }

    public void setMaxSpeed(double maxSpeed) {
        this.maxSpeed = maxSpeed;
    }

    public int getMaxStoredRejections() {
        return maxStoredRejections;
    }

    public void setMaxStoredRejections(int maxStoredRejections) {
        this.maxStoredRejections = maxStoredRejections;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }
}
