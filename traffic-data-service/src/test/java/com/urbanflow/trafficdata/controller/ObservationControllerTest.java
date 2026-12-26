package com.urbanflow.trafficdata.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.urbanflow.trafficdata.config.TraceIdFilter;
import com.urbanflow.trafficdata.dto.WindowResponse;
import com.urbanflow.trafficdata.exception.BadRequestException;
import com.urbanflow.trafficdata.exception.ConflictException;
import com.urbanflow.trafficdata.exception.GlobalExceptionHandler;
import com.urbanflow.trafficdata.exception.ResourceNotFoundException;
import com.urbanflow.trafficdata.service.ObservationService;
import com.urbanflow.trafficdata.service.WindowService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = ObservationController.class)
@Import({GlobalExceptionHandler.class, TraceIdFilter.class})
class ObservationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ObservationService observationService;

    @MockitoBean
    private WindowService windowService;

    @Test
    void getWindowShouldReturn200() throws Exception {
        WindowResponse win = new WindowResponse(
                2,
                List.of(Instant.parse("2012-05-01T00:00:00Z"), Instant.parse("2012-05-01T00:05:00Z")),
                List.of(1L, 2L),
                new double[][]{{60.0, 61.0}, {60.5, 61.5}}
        );
        when(windowService.getWindow(2, null)).thenReturn(win);

        mockMvc.perform(get("/api/observations/window").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.sensorIds.length()").value(2))
                .andExpect(jsonPath("$.values.length()").value(2));
    }

    @Test
    void getWindowWithZeroSizeShouldReturn400ErrorResponse() throws Exception {
        when(windowService.getWindow(0, null))
                .thenThrow(new BadRequestException("INVALID_WINDOW_SIZE", "size doit être entre 1 et 288"));

        mockMvc.perform(get("/api/observations/window").param("size", "0").header("X-Trace-Id", "tr-400"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_WINDOW_SIZE"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/observations/window"))
                .andExpect(jsonPath("$.traceId").value("tr-400"));
    }

    @Test
    void getWindowWhenEmptyShouldReturn404ErrorResponse() throws Exception {
        when(windowService.getWindow(null, null))
                .thenThrow(new ResourceNotFoundException("NO_OBSERVATIONS", "Aucune observation"));

        mockMvc.perform(get("/api/observations/window"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("NO_OBSERVATIONS"))
                .andExpect(jsonPath("$.path").value("/api/observations/window"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void getWindowWhenIncompleteShouldReturn409ErrorResponse() throws Exception {
        when(windowService.getWindow(48, "2012-05-01T00:00:00Z"))
                .thenThrow(new ConflictException("WINDOW_INCOMPLETE", "Fenêtre incomplète"));

        mockMvc.perform(get("/api/observations/window")
                        .param("size", "48")
                        .param("end", "2012-05-01T00:00:00Z"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("WINDOW_INCOMPLETE"))
                .andExpect(jsonPath("$.path").value("/api/observations/window"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }
}
