package com.urbanflow.trafficforecast.service;

/**
 * Calculateur pur (sans dépendance Spring) des métriques d'erreur MAE et RMSE.
 */
public class MetricsCalculator {

    public record ErrorMetrics(double mae, double rmse, int nbPoints) {
    }

    public ErrorMetrics compute(double[] observed, double[] predicted) {
        if (observed == null || predicted == null) {
            throw new IllegalArgumentException("Les séries observed et predicted ne peuvent pas être null.");
        }
        if (observed.length == 0 || observed.length != predicted.length) {
            throw new IllegalArgumentException(
                    "Les séries observed et predicted doivent être non vides et de même taille."
            );
        }

        int n = observed.length;
        double absSum = 0.0;
        double sqSum = 0.0;

        for (int i = 0; i < n; i++) {
            if (!Double.isFinite(observed[i]) || !Double.isFinite(predicted[i])) {
                throw new IllegalArgumentException("Les valeurs observed/predicted doivent être finies.");
            }
            double err = predicted[i] - observed[i];
            absSum += Math.abs(err);
            sqSum += err * err;
        }

        double mae = absSum / n;
        double rmse = Math.sqrt(sqSum / n);
        return new ErrorMetrics(mae, rmse, n);
    }
}
