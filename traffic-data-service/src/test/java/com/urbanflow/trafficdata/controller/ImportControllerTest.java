package com.urbanflow.trafficdata.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.urbanflow.trafficdata.config.TraceIdFilter;
import com.urbanflow.trafficdata.dto.ImportResponse;
import com.urbanflow.trafficdata.entity.FileFormat;
import com.urbanflow.trafficdata.entity.ImportStatus;
import com.urbanflow.trafficdata.exception.BadRequestException;
import com.urbanflow.trafficdata.exception.GlobalExceptionHandler;
import com.urbanflow.trafficdata.exception.UnsupportedFileTypeException;
import com.urbanflow.trafficdata.service.ImportService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@WebMvcTest(controllers = ImportController.class)
@Import({GlobalExceptionHandler.class, TraceIdFilter.class})
class ImportControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ImportService importService;

    @Test
    void importShouldReturn201WhenValid() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "speeds.csv",
                "text/csv",
                "sensorId,timestamp,speed\n1,2012-05-01T00:00:00Z,60.0\n".getBytes(StandardCharsets.UTF_8)
        );

        when(importService.importObservations(any(), eq("CSV"))).thenReturn(
                new ImportResponse(
                        1L,
                        "speeds.csv",
                        FileFormat.CSV,
                        ImportStatus.COMPLETED,
                        1,
                        1,
                        0,
                        Instant.parse("2012-05-01T00:00:00Z"),
                        Instant.parse("2012-05-01T00:00:01Z")
                )
        );

        mockMvc.perform(multipart("/api/data/import").file(file).param("format", "CSV"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.jobId").value(1))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.importedRows").value(1));
    }

    @Test
    void importShouldReturn400OnMissingColumns() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "bad.csv",
                "text/csv",
                "sensorId,timestamp\n1,2012-05-01T00:00:00Z\n".getBytes(StandardCharsets.UTF_8)
        );

        when(importService.importObservations(any(), eq("CSV")))
                .thenThrow(new BadRequestException("MISSING_COLUMNS", "Colonne speed manquante"));

        mockMvc.perform(multipart("/api/data/import").file(file).param("format", "CSV"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("MISSING_COLUMNS"))
                .andExpect(jsonPath("$.path").value("/api/data/import"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void importShouldReturn415OnUnsupportedExtension() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "notes.txt",
                "text/plain",
                "hello".getBytes(StandardCharsets.UTF_8)
        );

        when(importService.importObservations(any(), eq("CSV")))
                .thenThrow(new UnsupportedFileTypeException("UNSUPPORTED_MEDIA_TYPE", "Extension .txt non supportée"));

        mockMvc.perform(multipart("/api/data/import").file(file).param("format", "CSV"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415))
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test
    void importShouldReturn413WhenFileTooLarge() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "huge.csv",
                "text/csv",
                "data".getBytes(StandardCharsets.UTF_8)
        );

        when(importService.importObservations(any(), eq("CSV")))
                .thenThrow(new MaxUploadSizeExceededException(100L * 1024 * 1024));

        mockMvc.perform(multipart("/api/data/import").file(file).param("format", "CSV"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.status").value(413))
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"))
                .andExpect(jsonPath("$.path").value("/api/data/import"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }
}
