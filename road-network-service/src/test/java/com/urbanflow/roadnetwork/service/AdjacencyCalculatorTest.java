package com.urbanflow.roadnetwork.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.urbanflow.roadnetwork.service.AdjacencyCalculator.DirectedEdge;
import java.util.List;
import org.junit.jupiter.api.Test;

class AdjacencyCalculatorTest {

    private final AdjacencyCalculator calculator = new AdjacencyCalculator();

    @Test
    void shouldComputeExactSymmetricNormalizedAdjacencyWithIsolatedSensor() {
        // Graphe jouet à 4 capteurs : 1 <-> 2 <-> 3, et capteur 4 isolé (0 voisin)
        List<Long> sensorIds = List.of(1L, 2L, 3L, 4L);
        List<DirectedEdge> edges = List.of(
                new DirectedEdge(1L, 2L),
                new DirectedEdge(2L, 1L),
                new DirectedEdge(2L, 3L),
                new DirectedEdge(3L, 2L)
        );

        double[][] norm = calculator.computeNormalizedAdjacency(sensorIds, edges);

        assertEquals(4, norm.length);
        // Diagonale non nulle partout (auto-connexions A_hat = A + I)
        for (int i = 0; i < 4; i++) {
            assertTrue(norm[i][i] > 0.0, "La diagonale doit être strictement positive");
        }

        // Valeurs théoriques exactes de D^(-1/2) (A + I) D^(-1/2)
        // Degrés dans A_hat : deg(1)=2, deg(2)=3, deg(3)=2, deg(4)=1
        double invSqrt6 = 1.0 / Math.sqrt(6.0);
        assertEquals(0.5, norm[0][0], 1e-12);
        assertEquals(invSqrt6, norm[0][1], 1e-12);
        assertEquals(0.0, norm[0][2], 1e-12);
        assertEquals(0.0, norm[0][3], 1e-12);

        assertEquals(invSqrt6, norm[1][0], 1e-12);
        assertEquals(1.0 / 3.0, norm[1][1], 1e-12);
        assertEquals(invSqrt6, norm[1][2], 1e-12);
        assertEquals(0.0, norm[1][3], 1e-12);

        assertEquals(0.0, norm[2][0], 1e-12);
        assertEquals(invSqrt6, norm[2][1], 1e-12);
        assertEquals(0.5, norm[2][2], 1e-12);
        assertEquals(0.0, norm[2][3], 1e-12);

        // Capteur 4 isolé : diagonale = 1.0, hors-diagonale = 0.0
        assertEquals(0.0, norm[3][0], 1e-12);
        assertEquals(0.0, norm[3][1], 1e-12);
        assertEquals(0.0, norm[3][2], 1e-12);
        assertEquals(1.0, norm[3][3], 1e-12);

        // Symétrie parfaite de la matrice
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 4; j++) {
                assertEquals(norm[i][j], norm[j][i], 1e-12);
            }
        }
    }

    @Test
    void shouldApplyGaussianThresholdAtExactEpsilonBoundary() {
        double sigma = 3162.2776601683795;
        double epsilon = 0.5;

        // Distance critique exacte : exp(-d^2 / sigma^2) = 0.5  <=>  d = sigma * sqrt(ln(2))
        double boundaryDistance = sigma * Math.sqrt(-Math.log(epsilon));

        assertTrue(calculator.passesThreshold(0.5, epsilon), "kernel == epsilon doit passer le seuil");
        assertFalse(calculator.passesThreshold(Math.nextDown(0.5), epsilon), "kernel < epsilon doit être rejeté");

        double justInsideWeight = calculator.computeGaussianWeight(boundaryDistance - 1e-6, sigma);
        double justOutsideWeight = calculator.computeGaussianWeight(boundaryDistance + 1e-6, sigma);

        assertTrue(calculator.passesThreshold(justInsideWeight, epsilon));
        assertFalse(calculator.passesThreshold(justOutsideWeight, epsilon));
    }
}
