package com.urbanflow.roadnetwork.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

import com.urbanflow.roadnetwork.config.GraphProperties;
import com.urbanflow.roadnetwork.dto.GraphImportRequest;
import com.urbanflow.roadnetwork.dto.GraphResponse;
import com.urbanflow.roadnetwork.dto.NeighborResponse;
import com.urbanflow.roadnetwork.entity.Edge;
import com.urbanflow.roadnetwork.entity.Sensor;
import com.urbanflow.roadnetwork.exception.BadRequestException;
import com.urbanflow.roadnetwork.mapper.EdgeMapper;
import com.urbanflow.roadnetwork.mapper.SensorMapper;
import com.urbanflow.roadnetwork.repository.EdgeRepository;
import com.urbanflow.roadnetwork.repository.SensorRepository;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GraphServiceTest {

    @Mock
    private SensorRepository sensorRepository;

    @Mock
    private EdgeRepository edgeRepository;

    private GraphService graphService;
    private SensorService sensorService;

    @BeforeEach
    void setUp() {
        SensorMapper sensorMapper = new SensorMapper();
        EdgeMapper edgeMapper = new EdgeMapper();
        GraphProperties graphProperties = new GraphProperties();
        graphService = new GraphService(sensorRepository, edgeRepository, sensorMapper, edgeMapper, graphProperties);
        sensorService = new SensorService(sensorRepository, edgeRepository, sensorMapper, edgeMapper);
    }

    @Test
    void shouldRejectNonSquareDistanceMatrix() {
        GraphImportRequest request = new GraphImportRequest(
                new int[]{9, 18, 20},
                new double[][]{
                        {0.0, 100.0},
                        {100.0, 0.0},
                        {200.0, 300.0}
                },
                null,
                null
        );

        BadRequestException ex = assertThrows(BadRequestException.class, () -> graphService.importGraph(request));
        assertEquals("INVALID_GRAPH_IMPORT", ex.getCode());
    }

    @Test
    void shouldRejectDuplicateExternalIds() {
        GraphImportRequest request = new GraphImportRequest(
                new int[]{9, 18, 9},
                new double[][]{
                        {0.0, 100.0, 200.0},
                        {100.0, 0.0, 150.0},
                        {200.0, 150.0, 0.0}
                },
                null,
                null
        );

        BadRequestException ex = assertThrows(BadRequestException.class, () -> graphService.importGraph(request));
        assertEquals("INVALID_GRAPH_IMPORT", ex.getCode());
    }

    @Test
    void shouldCreateEdgesOnlyWhenKernelMeetsEpsilonAndCreateSensorsInAscendingExternalIdOrder() {
        double sigma = 1000.0;
        double epsilon = 0.5;
        // Distance critique : 1000 * sqrt(ln(2)) ~= 832.554611
        double distAtOrBelowThreshold = 832.5546; // kernel >= 0.5 -> crée l'arête
        double distJustAboveThreshold = 832.5547; // kernel < 0.5  -> pas d'arête

        AtomicLong idGen = new AtomicLong(1L);
        when(sensorRepository.findByExternalIdIn(anyCollection())).thenReturn(Collections.emptyList());
        when(sensorRepository.save(any(Sensor.class))).thenAnswer(inv -> {
            Sensor s = inv.getArgument(0);
            s.setId(idGen.getAndIncrement());
            return s;
        });
        when(edgeRepository.saveAll(anyList())).thenAnswer(inv -> {
            List<Edge> list = inv.getArgument(0);
            long edgeId = 1L;
            for (Edge e : list) {
                e.setId(edgeId++);
            }
            return list;
        });

        // externalIds non triés en entrée (20, 9, 167) -> les IDs générés doivent suivre 9->1, 20->2, 167->3
        GraphImportRequest request = new GraphImportRequest(
                new int[]{20, 9, 167},
                new double[][]{
                        {0.0, distAtOrBelowThreshold, distJustAboveThreshold},
                        {distAtOrBelowThreshold, 0.0, distJustAboveThreshold},
                        {distJustAboveThreshold, distJustAboveThreshold, 0.0}
                },
                epsilon,
                sigma
        );

        GraphResponse response = graphService.importGraph(request);

        assertEquals(3, response.sensors().size());
        assertEquals(9, response.sensors().get(0).externalId());
        assertEquals(1L, response.sensors().get(0).id());
        assertEquals(20, response.sensors().get(1).externalId());
        assertEquals(2L, response.sensors().get(1).id());
        assertEquals(167, response.sensors().get(2).externalId());
        assertEquals(3L, response.sensors().get(2).id());

        // Seule la paire 9 <-> 20 passe le seuil (2 arêtes orientées) ; 167 reste isolé
        assertEquals(2, response.edges().size());
    }

    @Test
    void shouldReturnEmptyNeighborsListForIsolatedSensor() {
        Sensor isolated = new Sensor(167, "Sensor 167", null, null, true);
        isolated.setId(43L);
        when(sensorRepository.findById(43L)).thenReturn(Optional.of(isolated));
        when(edgeRepository.findActiveOutgoingEdgesBySourceId(43L)).thenReturn(Collections.emptyList());

        List<NeighborResponse> neighbors = sensorService.getNeighbors(43L);

        assertTrue(neighbors.isEmpty());
    }
}
