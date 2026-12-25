package com.urbanflow.roadnetwork.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "urbanflow.graph")
public class GraphProperties {

    /**
     * Paramètre sigma du noyau gaussien exp(-d^2 / sigma^2) sur les distances brutes PeMSD7.
     * Équivalent à d_norm = d / 10000 avec sigma_norm^2 = 0.1 -> sigma = 1000 * sqrt(10).
     */
    private double sigma = 3162.2776601683795;

    /**
     * Seuil minimal du noyau gaussien pour créer une arête lors de l'import du graphe.
     */
    private double epsilon = 0.5;

    public double getSigma() {
        return sigma;
    }

    public void setSigma(double sigma) {
        this.sigma = sigma;
    }

    public double getEpsilon() {
        return epsilon;
    }

    public void setEpsilon(double epsilon) {
        this.epsilon = epsilon;
    }
}
