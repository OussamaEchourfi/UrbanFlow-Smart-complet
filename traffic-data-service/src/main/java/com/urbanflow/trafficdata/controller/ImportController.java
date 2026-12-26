package com.urbanflow.trafficdata.controller;

import com.urbanflow.trafficdata.dto.ImportRejectionResponse;
import com.urbanflow.trafficdata.dto.ImportResponse;
import com.urbanflow.trafficdata.dto.PageResponse;
import com.urbanflow.trafficdata.service.ImportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/data")
@Tag(name = "Data Import", description = "Import en streaming et suivi des jobs d'observations")
public class ImportController {

    private final ImportService importService;

    public ImportController(ImportService importService) {
        this.importService = importService;
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Importer un fichier CSV ou JSON d'observations de vitesse en streaming")
    public ImportResponse importObservations(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "format", required = false) String format) {
        return importService.importObservations(file, format);
    }

    @GetMapping("/imports")
    @Operation(summary = "Lister les jobs d'import (paginé)")
    public PageResponse<ImportResponse> listImports(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return importService.listImports(page, size);
    }

    @GetMapping("/imports/{id}")
    @Operation(summary = "Consulter un job d'import par son identifiant")
    public ImportResponse getImport(@PathVariable Long id) {
        return importService.getImport(id);
    }

    @GetMapping("/imports/{id}/rejections")
    @Operation(summary = "Lister les lignes rejetées d'un job d'import")
    public PageResponse<ImportRejectionResponse> listRejections(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "100") int size) {
        return importService.listRejections(id, page, size);
    }
}
