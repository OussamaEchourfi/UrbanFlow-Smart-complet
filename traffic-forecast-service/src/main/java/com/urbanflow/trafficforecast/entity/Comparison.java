package com.urbanflow.trafficforecast.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "comparison")
public class Comparison {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "prediction_id", nullable = false, unique = true)
    private Long predictionId;

    @Column(name = "mae", nullable = false)
    private double mae;

    @Column(name = "rmse", nullable = false)
    private double rmse;

    @Column(name = "nb_points", nullable = false)
    private int nbPoints;

    @Column(name = "computed_at", nullable = false)
    private Instant computedAt;

    public Comparison() {
    }

    public Comparison(Long predictionId, double mae, double rmse, int nbPoints, Instant computedAt) {
        this.predictionId = predictionId;
        this.mae = mae;
        this.rmse = rmse;
        this.nbPoints = nbPoints;
        this.computedAt = computedAt;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getPredictionId() {
        return predictionId;
    }

    public void setPredictionId(Long predictionId) {
        this.predictionId = predictionId;
    }

    public double getMae() {
        return mae;
    }

    public void setMae(double mae) {
        this.mae = mae;
    }

    public double getRmse() {
        return rmse;
    }

    public void setRmse(double rmse) {
        this.rmse = rmse;
    }

    public int getNbPoints() {
        return nbPoints;
    }

    public void setNbPoints(int nbPoints) {
        this.nbPoints = nbPoints;
    }

    public Instant getComputedAt() {
        return computedAt;
    }

    public void setComputedAt(Instant computedAt) {
        this.computedAt = computedAt;
    }
}
