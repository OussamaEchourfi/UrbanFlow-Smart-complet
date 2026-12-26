package com.urbanflow.trafficforecast.config;

import com.urbanflow.trafficforecast.entity.ModelType;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "urbanflow.forecast")
public class ForecastProperties {

    private int windowSize = 48;
    private int expectedSensors = 50;
    private int stepMinutes = 5;
    private int horizonSteps = 3;
    private ModelType defaultModel = ModelType.GCN_LSTM;

    public int getWindowSize() {
        return windowSize;
    }

    public void setWindowSize(int windowSize) {
        this.windowSize = windowSize;
    }

    public int getExpectedSensors() {
        return expectedSensors;
    }

    public void setExpectedSensors(int expectedSensors) {
        this.expectedSensors = expectedSensors;
    }

    public int getStepMinutes() {
        return stepMinutes;
    }

    public void setStepMinutes(int stepMinutes) {
        this.stepMinutes = stepMinutes;
    }

    public int getHorizonSteps() {
        return horizonSteps;
    }

    public void setHorizonSteps(int horizonSteps) {
        this.horizonSteps = horizonSteps;
    }

    public ModelType getDefaultModel() {
        return defaultModel;
    }

    public void setDefaultModel(ModelType defaultModel) {
        this.defaultModel = defaultModel;
    }
}
