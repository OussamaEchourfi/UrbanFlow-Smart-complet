package com.urbanflow.trafficforecast.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.urbanflow.trafficforecast.service.MetricsCalculator.ErrorMetrics;
import org.junit.jupiter.api.Test;

class MetricsCalculatorTest {

    private final MetricsCalculator calculator = new MetricsCalculator();

    @Test
    void shouldComputeExactMaeAndRmse() {
        // Erreurs : (11 - 10) = +1, (18 - 20) = -2, (32 - 30) = +2
        // MAE  = (1 + 2 + 2) / 3 = 5 / 3
        // RMSE = sqrt((1 + 4 + 4) / 3) = sqrt(3)
        double[] observed = {10.0, 20.0, 30.0};
        double[] predicted = {11.0, 18.0, 32.0};

        ErrorMetrics metrics = calculator.compute(observed, predicted);

        assertEquals(3, metrics.nbPoints());
        assertEquals(5.0 / 3.0, metrics.mae(), 1e-12);
        assertEquals(Math.sqrt(3.0), metrics.rmse(), 1e-12);
    }

    @Test
    void shouldRejectMismatchedArrayLengths() {
        assertThrows(
                IllegalArgumentException.class,
                () -> calculator.compute(new double[]{50.0, 60.0}, new double[]{50.0})
        );
    }

    @Test
    void shouldRejectEmptyOrNonFiniteArrays() {
        assertThrows(
                IllegalArgumentException.class,
                () -> calculator.compute(new double[]{}, new double[]{})
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> calculator.compute(new double[]{Double.NaN}, new double[]{60.0})
        );
    }
}
