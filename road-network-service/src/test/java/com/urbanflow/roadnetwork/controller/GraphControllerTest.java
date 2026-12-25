package com.urbanflow.roadnetwork.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.urbanflow.roadnetwork.config.TraceIdFilter;
import com.urbanflow.roadnetwork.dto.EdgeResponse;
import com.urbanflow.roadnetwork.dto.GraphImportRequest;
import com.urbanflow.roadnetwork.dto.GraphResponse;
import com.urbanflow.roadnetwork.dto.SensorResponse;
import com.urbanflow.roadnetwork.exception.BadRequestException;
import com.urbanflow.roadnetwork.exception.ConflictException;
import com.urbanflow.roadnetwork.exception.GlobalExceptionHandler;
import com.urbanflow.roadnetwork.service.GraphService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = GraphController.class)
@Import({GlobalExceptionHandler.class, TraceIdFilter.class})
class GraphControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private GraphService graphService;

    @Test
    void importGraphShouldReturn201() throws Exception {
        GraphResponse graph = new GraphResponse(
                List.of(
                        new SensorResponse(1L, 9, "Sensor 9", null, null, true),
                        new SensorResponse(2L, 18, "Sensor 18", null, null, true)
                ),
                List.of(
                        new EdgeResponse(1L, 1L, 2L, 500.0, 0.9753),
                        new EdgeResponse(2L, 2L, 1L, 500.0, 0.9753)
                )
        );
        when(graphService.importGraph(any(GraphImportRequest.class))).thenReturn(graph);

        mockMvc.perform(post("/api/graph/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "externalIds": [9, 18],
                                  "distances": [[0.0, 500.0], [500.0, 0.0]]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sensors.length()").value(2))
                .andExpect(jsonPath("$.edges.length()").value(2));
    }

    @Test
    void importInvalidGraphShouldReturn400ErrorResponse() throws Exception {
        when(graphService.importGraph(any(GraphImportRequest.class)))
                .thenThrow(new BadRequestException("INVALID_GRAPH_IMPORT", "Matrice non carrée"));

        mockMvc.perform(post("/api/graph/import")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "externalIds": [9, 18],
                                  "distances": [[0.0]]
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_GRAPH_IMPORT"))
                .andExpect(jsonPath("$.message").value("Matrice non carrée"))
                .andExpect(jsonPath("$.path").value("/api/graph/import"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void getAdjacencyOnEmptyGraphShouldReturn409ErrorResponse() throws Exception {
        when(graphService.getAdjacency())
                .thenThrow(new ConflictException("GRAPH_EMPTY", "Le graphe est vide : aucun capteur actif."));

        mockMvc.perform(get("/api/graph/adjacency").header("X-Trace-Id", "trace-graph-409"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("GRAPH_EMPTY"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/graph/adjacency"))
                .andExpect(jsonPath("$.traceId").value("trace-graph-409"));
    }
}
