package com.urbanflow.roadnetwork.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.urbanflow.roadnetwork.config.TraceIdFilter;
import com.urbanflow.roadnetwork.dto.SensorRequest;
import com.urbanflow.roadnetwork.dto.SensorResponse;
import com.urbanflow.roadnetwork.exception.ConflictException;
import com.urbanflow.roadnetwork.exception.GlobalExceptionHandler;
import com.urbanflow.roadnetwork.exception.ResourceNotFoundException;
import com.urbanflow.roadnetwork.service.SensorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = SensorController.class)
@Import({GlobalExceptionHandler.class, TraceIdFilter.class})
class SensorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SensorService sensorService;

    @Test
    void createSensorShouldReturn201() throws Exception {
        when(sensorService.createSensor(any(SensorRequest.class)))
                .thenReturn(new SensorResponse(1L, 9, "Sensor 9", 10.5, 20.5, true));

        mockMvc.perform(post("/api/sensors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Trace-Id", "trace-sensor-201")
                        .content("""
                                {"externalId": 9, "name": "Sensor 9", "displayX": 10.5, "displayY": 20.5}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Trace-Id", "trace-sensor-201"))
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.externalId").value(9))
                .andExpect(jsonPath("$.active").value(true));
    }

    @Test
    void createSensorWithoutExternalIdShouldReturn400ErrorResponse() throws Exception {
        mockMvc.perform(post("/api/sensors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "Missing External Id"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(header().exists("X-Trace-Id"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/sensors"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void getUnknownSensorShouldReturn404ErrorResponse() throws Exception {
        when(sensorService.getSensor(9999L))
                .thenThrow(new ResourceNotFoundException("SENSOR_NOT_FOUND", "Capteur introuvable : id=9999"));

        mockMvc.perform(get("/api/sensors/9999").header("X-Trace-Id", "trace-404"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("SENSOR_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Capteur introuvable : id=9999"))
                .andExpect(jsonPath("$.path").value("/api/sensors/9999"))
                .andExpect(jsonPath("$.traceId").value("trace-404"));
    }

    @Test
    void createDuplicateSensorShouldReturn409ErrorResponse() throws Exception {
        when(sensorService.createSensor(any(SensorRequest.class)))
                .thenThrow(new ConflictException("SENSOR_ALREADY_EXISTS", "Un capteur avec externalId=9 existe déjà."));

        mockMvc.perform(post("/api/sensors")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"externalId": 9, "name": "Sensor 9"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("SENSOR_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/sensors"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }
}
