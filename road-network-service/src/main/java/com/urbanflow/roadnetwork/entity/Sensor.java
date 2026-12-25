package com.urbanflow.roadnetwork.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "sensor")
public class Sensor {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "external_id", nullable = false, unique = true)
    private Integer externalId;

    @Column(name = "name", length = 100)
    private String name;

    @Column(name = "display_x")
    private Double displayX;

    @Column(name = "display_y")
    private Double displayY;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    public Sensor() {
    }

    public Sensor(Integer externalId, String name, Double displayX, Double displayY, boolean active) {
        this.externalId = externalId;
        this.name = name;
        this.displayX = displayX;
        this.displayY = displayY;
        this.active = active;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Integer getExternalId() {
        return externalId;
    }

    public void setExternalId(Integer externalId) {
        this.externalId = externalId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Double getDisplayX() {
        return displayX;
    }

    public void setDisplayX(Double displayX) {
        this.displayX = displayX;
    }

    public Double getDisplayY() {
        return displayY;
    }

    public void setDisplayY(Double displayY) {
        this.displayY = displayY;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
