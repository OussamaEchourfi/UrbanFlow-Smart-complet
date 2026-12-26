package com.urbanflow.trafficforecast.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.urbanflow.trafficforecast.config.TraceIdFilter;
import com.urbanflow.trafficforecast.dto.PredictedValueResponse;
import com.urbanflow.trafficforecast.dto.PredictionResponse;
import com.urbanflow.trafficforecast.entity.ModelType;
import com.urbanflow.trafficforecast.entity.PredictionStatus;
import com.urbanflow.trafficforecast.exception.ConflictException;
import com.urbanflow.trafficforecast.exception.GlobalExceptionHandler;
import com.urbanflow.trafficforecast.exception.ResourceNotFoundException;
import com.urbanflow.trafficforecast.exception.ServiceUnavailableException;
import com.urbanflow.trafficforecast.service.ComparisonService;
import com.urbanflow.trafficforecast.service.PredictionService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = PredictionController.class)
@Import({GlobalExceptionHandler.class, TraceIdFilter.class})
class PredictionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PredictionService predictionService;

    @MockitoBean
    private ComparisonService comparisonService;

    @Test
    void createPredictionShouldReturn201() throws Exception {
        PredictionResponse response = new PredictionResponse(
                1L,
                1L,
                ModelType.GCN_LSTM,
                "L48-4244d156",
                15,
                Instant.parse("2012-06-07T13:30:00Z"),
                Instant.parse("2026-12-26T15:00:00Z"),
                35.2,
                48.9,
                PredictionStatus.SUCCESS,
                null,
                "anonymous",
                List.of(
                        new PredictedValueResponse(1, 5, Instant.parse("2012-06-07T13:35:00Z"), 61.2),
                        new PredictedValueResponse(2, 10, Instant.parse("2012-06-07T13:40:00Z"), 60.8),
                        new PredictedValueResponse(3, 15, Instant.parse("2012-06-07T13:45:00Z"), 60.4)
                )
        );
        when(predictionService.createPrediction(any(), any())).thenReturn(response);

        mockMvc.perform(post("/api/predictions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sensorId": 1, "modelType": "GCN_LSTM", "referenceTime": "2012-06-07T13:30:00Z"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.horizonMinutes").value(15))
                .andExpect(jsonPath("$.values.length()").value(3));
    }

    @Test
    void createPredictionWithMissingOrNegativeSensorIdOrInvalidModelShouldReturn400() throws Exception {
        // sensorId absent
        mockMvc.perform(post("/api/predictions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"modelType": "LSTM"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.path").value("/api/predictions"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());

        // sensorId négatif
        mockMvc.perform(post("/api/predictions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sensorId": -5, "modelType": "LSTM"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        // modelType invalide
        mockMvc.perform(post("/api/predictions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sensorId": 1, "modelType": "INVALID_MODEL"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void getUnknownPredictionShouldReturn404ErrorResponse() throws Exception {
        when(predictionService.getPrediction(404L))
                .thenThrow(new ResourceNotFoundException("PREDICTION_NOT_FOUND", "Introuvable"));

        mockMvc.perform(get("/api/predictions/404").header("X-Trace-Id", "tr-pred-404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("PREDICTION_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Introuvable"))
                .andExpect(jsonPath("$.path").value("/api/predictions/404"))
                .andExpect(jsonPath("$.traceId").value("tr-pred-404"));
    }

    @Test
    void compareFailedPredictionShouldReturn409ErrorResponse() throws Exception {
        when(comparisonService.comparePrediction(9L))
                .thenThrow(new ConflictException("PREDICTION_FAILED", "Prévision en échec"));

        mockMvc.perform(get("/api/predictions/9/comparison"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("PREDICTION_FAILED"))
                .andExpect(jsonPath("$.path").value("/api/predictions/9/comparison"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void createPredictionWhenCircuitOpenShouldReturn503ErrorResponse() throws Exception {
        when(predictionService.createPrediction(any(), any()))
                .thenThrow(new ServiceUnavailableException("CIRCUIT_OPEN", "Circuit ouvert (id=12)"));

        mockMvc.perform(post("/api/predictions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sensorId": 1, "modelType": "GCN_LSTM"}
                                """))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.code").value("CIRCUIT_OPEN"))
                .andExpect(jsonPath("$.message").value("Circuit ouvert (id=12)"))
                .andExpect(jsonPath("$.path").value("/api/predictions"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }
}
