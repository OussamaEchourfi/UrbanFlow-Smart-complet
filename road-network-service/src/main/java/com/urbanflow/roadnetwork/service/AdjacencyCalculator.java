package com.urbanflow.roadnetwork.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Calculateur pur (sans dépendance Spring) du noyau gaussien et de la matrice d'adjacence
 * normalisée symétrique de Kipf & Welling : D^(-1/2) (A_raw + I) D^(-1/2).
 */
public class AdjacencyCalculator {

    public static final String NORMALIZATION_CONVENTION = "symmetric";

    public record DirectedEdge(long sourceId, long targetId) {
    }

    public double computeGaussianWeight(double distance, double sigma) {
        if (!Double.isFinite(sigma) || sigma <= 0.0) {
            throw new IllegalArgumentException("sigma doit être un réel strictement positif.");
        }
        if (!Double.isFinite(distance) || distance < 0.0) {
            throw new IllegalArgumentException("distance doit être un réel positif ou nul.");
        }
        return Math.exp(-(distance * distance) / (sigma * sigma));
    }

    public boolean passesThreshold(double kernelWeight, double epsilon) {
        if (!Double.isFinite(epsilon) || epsilon <= 0.0 || epsilon > 1.0) {
            throw new IllegalArgumentException("epsilon doit appartenir à l'intervalle ]0, 1].");
        }
        return kernelWeight >= epsilon;
    }

    /**
     * Construit A_norm = D^(-1/2) * (A_raw + I) * D^(-1/2), avec :
     * - A_raw[i][j] = 1.0 si une arête orientée i -> j existe (i != j), sinon 0.0 ;
     * - A_hat = A_raw + I (auto-connexion de poids 1.0 sur la diagonale) ;
     * - D_ii = somme de la ligne i de A_hat.
     */
    public double[][] computeNormalizedAdjacency(List<Long> orderedSensorIds, List<DirectedEdge> edges) {
        if (orderedSensorIds == null || orderedSensorIds.isEmpty()) {
            throw new IllegalArgumentException("La liste des capteurs ne peut pas être vide.");
        }

        int n = orderedSensorIds.size();
        Map<Long, Integer> indexById = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) {
            Long id = orderedSensorIds.get(i);
            if (id == null) {
                throw new IllegalArgumentException("Les identifiants de capteurs ne peuvent pas être null.");
            }
            if (indexById.put(id, i) != null) {
                throw new IllegalArgumentException("Identifiant de capteur dupliqué : " + id);
            }
        }

        double[][] aHat = new double[n][n];
        for (int i = 0; i < n; i++) {
            aHat[i][i] = 1.0;
        }

        if (edges != null) {
            for (DirectedEdge edge : edges) {
                if (edge == null || edge.sourceId() == edge.targetId()) {
                    continue;
                }
                Integer srcIdx = indexById.get(edge.sourceId());
                Integer dstIdx = indexById.get(edge.targetId());
                if (srcIdx != null && dstIdx != null) {
                    aHat[srcIdx][dstIdx] = 1.0;
                }
            }
        }

        double[] invSqrtDeg = new double[n];
        for (int i = 0; i < n; i++) {
            double rowSum = 0.0;
            for (int j = 0; j < n; j++) {
                rowSum += aHat[i][j];
            }
            invSqrtDeg[i] = 1.0 / Math.sqrt(rowSum);
        }

        double[][] aNorm = new double[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                aNorm[i][j] = aHat[i][j] * invSqrtDeg[i] * invSqrtDeg[j];
            }
        }
        return aNorm;
    }
}
