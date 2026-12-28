package com.urbanflow.trafficdata.service;

import com.urbanflow.trafficdata.client.RoadNetworkClient;
import com.urbanflow.trafficdata.client.RoadNetworkClient.SensorStatus;
import com.urbanflow.trafficdata.config.DataProperties;
import com.urbanflow.trafficdata.event.DataImportEventPublisher;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import com.urbanflow.trafficdata.dto.ImportRejectionResponse;
import com.urbanflow.trafficdata.dto.ImportResponse;
import com.urbanflow.trafficdata.dto.PageResponse;
import com.urbanflow.trafficdata.entity.FileFormat;
import com.urbanflow.trafficdata.entity.ImportJob;
import com.urbanflow.trafficdata.entity.ImportRejection;
import com.urbanflow.trafficdata.exception.BadRequestException;
import com.urbanflow.trafficdata.exception.ResourceNotFoundException;
import com.urbanflow.trafficdata.exception.UnsupportedFileTypeException;
import com.urbanflow.trafficdata.mapper.ImportJobMapper;
import com.urbanflow.trafficdata.repository.ImportJobRepository;
import com.urbanflow.trafficdata.repository.ImportRejectionRepository;
import com.urbanflow.trafficdata.repository.ObservationBulkWriter;
import com.urbanflow.trafficdata.repository.ObservationBulkWriter.ValidObservationRow;
import com.urbanflow.trafficdata.service.ObservationValidator.ValidationResult;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ImportService {

    private static final int MAX_PAGE_SIZE = 1000;

    private record SensorTimestampKey(long sensorId, Instant timestamp) {
    }

    private static final class ImportAccumulator {
        long jobId;
        boolean jobCreated;
        int totalRows;
        int importedRows;
        int rejectedRows;
        int storedRejectionsCount;
    }

    private final ObservationFileParser fileParser;
    private final ObservationValidator validator;
    private final RoadNetworkClient roadNetworkClient;
    private final ObservationBulkWriter bulkWriter;
    private final ImportJobTxService jobTxService;
    private final ImportJobRepository importJobRepository;
    private final ImportRejectionRepository importRejectionRepository;
    private final ImportJobMapper importJobMapper;
    private final DataProperties dataProperties;
    private final DataImportEventPublisher eventPublisher;

    public ImportService(
            ObservationFileParser fileParser,
            ObservationValidator validator,
            RoadNetworkClient roadNetworkClient,
            ObservationBulkWriter bulkWriter,
            ImportJobTxService jobTxService,
            ImportJobRepository importJobRepository,
            ImportRejectionRepository importRejectionRepository,
            ImportJobMapper importJobMapper,
            DataProperties dataProperties) {
        this(fileParser, validator, roadNetworkClient, bulkWriter, jobTxService,
                importJobRepository, importRejectionRepository, importJobMapper, dataProperties, null);
    }

    @Autowired
    public ImportService(
            ObservationFileParser fileParser,
            ObservationValidator validator,
            RoadNetworkClient roadNetworkClient,
            ObservationBulkWriter bulkWriter,
            ImportJobTxService jobTxService,
            ImportJobRepository importJobRepository,
            ImportRejectionRepository importRejectionRepository,
            ImportJobMapper importJobMapper,
            DataProperties dataProperties,
            ObjectProvider<DataImportEventPublisher> eventPublisherProvider) {
        this.fileParser = fileParser;
        this.validator = validator;
        this.roadNetworkClient = roadNetworkClient;
        this.bulkWriter = bulkWriter;
        this.jobTxService = jobTxService;
        this.importJobRepository = importJobRepository;
        this.importRejectionRepository = importRejectionRepository;
        this.importJobMapper = importJobMapper;
        this.dataProperties = dataProperties;
        this.eventPublisher = eventPublisherProvider != null ? eventPublisherProvider.getIfAvailable() : null;
    }

    public ImportResponse importObservations(MultipartFile file, String rawFormat) {
        FileFormat format = parseAndValidateFormat(rawFormat);
        validateMultipartFile(file, format);

        String safeFileName = sanitizeFileName(file.getOriginalFilename(), format);
        int batchSize = Math.max(1, dataProperties.getBatchSize());
        int maxStoredRejections = Math.max(0, dataProperties.getMaxStoredRejections());

        ImportAccumulator acc = new ImportAccumulator();
        Map<Long, SensorStatus> sensorCache = new HashMap<>();
        List<ValidObservationRow> pendingBatch = new ArrayList<>(batchSize);
        Set<SensorTimestampKey> batchSeenKeys = new HashSet<>(batchSize * 2);
        List<ImportRejection> pendingRejections = new ArrayList<>();

        try (InputStream is = file.getInputStream()) {
            fileParser.parseStream(
                    is,
                    format,
                    () -> {
                        ImportJob created = jobTxService.createRunningJob(safeFileName, format);
                        acc.jobId = created.getId();
                        acc.jobCreated = true;
                    },
                    rawRow -> {
                        acc.totalRows++;
                        ValidationResult vr = validator.validateSyntaxAndRange(rawRow);
                        if (vr instanceof ValidationResult.Rejected rej) {
                            acc.rejectedRows++;
                            enqueueRejection(acc, pendingRejections, maxStoredRejections, rej.lineNumber(), rej.reason());
                            return;
                        }

                        ValidObservationRow validRow = ((ValidationResult.Valid) vr).row();
                        SensorStatus status = sensorCache.computeIfAbsent(
                                validRow.sensorId(),
                                roadNetworkClient::checkSensor
                        );
                        if (status == SensorStatus.NOT_FOUND) {
                            acc.rejectedRows++;
                            enqueueRejection(acc, pendingRejections, maxStoredRejections, validRow.lineNumber(), "UNKNOWN_SENSOR");
                            return;
                        }
                        if (status == SensorStatus.INACTIVE) {
                            acc.rejectedRows++;
                            enqueueRejection(acc, pendingRejections, maxStoredRejections, validRow.lineNumber(), "SENSOR_INACTIVE");
                            return;
                        }

                        SensorTimestampKey key = new SensorTimestampKey(validRow.sensorId(), validRow.timestamp());
                        if (!batchSeenKeys.add(key)) {
                            acc.rejectedRows++;
                            enqueueRejection(acc, pendingRejections, maxStoredRejections, validRow.lineNumber(), "DUPLICATE");
                            return;
                        }

                        pendingBatch.add(validRow);
                        if (pendingBatch.size() >= batchSize) {
                            flushObservationBatch(acc, pendingBatch, batchSeenKeys, pendingRejections, maxStoredRejections);
                        }
                    }
            );

            if (!pendingBatch.isEmpty()) {
                flushObservationBatch(acc, pendingBatch, batchSeenKeys, pendingRejections, maxStoredRejections);
            }
            if (!pendingRejections.isEmpty()) {
                jobTxService.saveRejections(pendingRejections);
                pendingRejections.clear();
            }

            ImportJob completed = jobTxService.markCompleted(
                    acc.jobId,
                    acc.totalRows,
                    acc.importedRows,
                    acc.rejectedRows
            );
            if (eventPublisher != null) {
                eventPublisher.publishImportCompleted(completed);
            }
            return importJobMapper.toResponse(completed);
        } catch (RuntimeException ex) {
            if (acc.jobCreated) {
                if (!pendingRejections.isEmpty()) {
                    try {
                        jobTxService.saveRejections(pendingRejections);
                    } catch (RuntimeException ignored) {
                        // On privilégie la persistance du statut FAILED
                    }
                }
                jobTxService.markFailed(acc.jobId, acc.totalRows, acc.importedRows, acc.rejectedRows);
            }
            throw ex;
        } catch (IOException ex) {
            if (acc.jobCreated) {
                jobTxService.markFailed(acc.jobId, acc.totalRows, acc.importedRows, acc.rejectedRows);
            }
            throw new BadRequestException("FILE_READ_ERROR", "Impossible de lire le fichier téléversé : " + ex.getMessage());
        }
    }

    private void flushObservationBatch(
            ImportAccumulator acc,
            List<ValidObservationRow> pendingBatch,
            Set<SensorTimestampKey> batchSeenKeys,
            List<ImportRejection> pendingRejections,
            int maxStoredRejections) {
        int firstLine = pendingBatch.get(0).lineNumber();
        int attempted = pendingBatch.size();
        int inserted = bulkWriter.writeBatch(acc.jobId, pendingBatch);
        int duplicatesInDb = attempted - inserted;

        acc.importedRows += inserted;
        if (duplicatesInDb > 0) {
            acc.rejectedRows += duplicatesInDb;
            enqueueRejection(
                    acc,
                    pendingRejections,
                    maxStoredRejections,
                    firstLine,
                    "DUPLICATE x " + duplicatesInDb + " lignes"
            );
        }

        if (pendingRejections.size() >= 250) {
            jobTxService.saveRejections(pendingRejections);
            pendingRejections.clear();
        }

        pendingBatch.clear();
        batchSeenKeys.clear();
    }

    private static void enqueueRejection(
            ImportAccumulator acc,
            List<ImportRejection> pendingRejections,
            int maxStoredRejections,
            int lineNumber,
            String reason) {
        if (acc.storedRejectionsCount < maxStoredRejections) {
            pendingRejections.add(new ImportRejection(acc.jobId, lineNumber, reason));
            acc.storedRejectionsCount++;
        }
    }

    private static FileFormat parseAndValidateFormat(String rawFormat) {
        if (rawFormat == null || rawFormat.isBlank()) {
            throw new BadRequestException("INVALID_FORMAT", "Le paramètre 'format' est obligatoire (CSV ou JSON).");
        }
        try {
            return FileFormat.valueOf(rawFormat.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BadRequestException(
                    "INVALID_FORMAT",
                    "Valeur invalide pour 'format' : '" + rawFormat + "' (attendu : CSV ou JSON)."
            );
        }
    }

    private static void validateMultipartFile(MultipartFile file, FileFormat format) {
        if (file == null) {
            throw new BadRequestException("EMPTY_FILE", "Le fichier 'file' est obligatoire.");
        }

        String originalName = file.getOriginalFilename();
        if (originalName != null && !originalName.isBlank()) {
            String lower = originalName.trim().toLowerCase(Locale.ROOT);
            int dotIdx = lower.lastIndexOf('.');
            if (dotIdx >= 0) {
                String ext = lower.substring(dotIdx);
                if (!ext.equals(".csv") && !ext.equals(".json")) {
                    throw new UnsupportedFileTypeException(
                            "UNSUPPORTED_MEDIA_TYPE",
                            "Extension de fichier non supportée : '" + ext + "' (attendu : .csv ou .json)."
                    );
                }
                if (format == FileFormat.CSV && !ext.equals(".csv")) {
                    throw new UnsupportedFileTypeException(
                            "UNSUPPORTED_MEDIA_TYPE",
                            "Le fichier '" + originalName + "' ne correspond pas au format CSV demandé."
                    );
                }
                if (format == FileFormat.JSON && !ext.equals(".json")) {
                    throw new UnsupportedFileTypeException(
                            "UNSUPPORTED_MEDIA_TYPE",
                            "Le fichier '" + originalName + "' ne correspond pas au format JSON demandé."
                    );
                }
            }
        }

        String contentType = file.getContentType();
        if (contentType != null && !contentType.isBlank()) {
            String ct = contentType.toLowerCase(Locale.ROOT);
            boolean hasValidExt = originalName != null
                    && (originalName.toLowerCase(Locale.ROOT).endsWith(".csv")
                    || originalName.toLowerCase(Locale.ROOT).endsWith(".json"));
            if (!hasValidExt
                    && !ct.contains("csv")
                    && !ct.contains("json")
                    && !ct.contains("octet-stream")) {
                throw new UnsupportedFileTypeException(
                        "UNSUPPORTED_MEDIA_TYPE",
                        "Type MIME non supporté : " + contentType
                );
            }
        }

        if (file.isEmpty()) {
            throw new BadRequestException("EMPTY_FILE", "Le fichier téléversé est vide.");
        }
    }

    private static String sanitizeFileName(String originalFilename, FileFormat format) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return "upload." + format.name().toLowerCase(Locale.ROOT);
        }
        String name = originalFilename.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        return name.length() > 255 ? name.substring(0, 255) : name;
    }

    @Transactional(readOnly = true)
    public PageResponse<ImportResponse> listImports(int page, int size) {
        validatePagination(page, size, 500);
        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Order.desc("startedAt"), Sort.Order.desc("id"))
        );
        Page<ImportJob> jobPage = importJobRepository.findAll(pageable);
        List<ImportResponse> items = jobPage.getContent().stream()
                .map(importJobMapper::toResponse)
                .toList();
        return new PageResponse<>(items, jobPage.getNumber(), jobPage.getSize(), jobPage.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ImportResponse getImport(Long id) {
        ImportJob job = importJobRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "IMPORT_NOT_FOUND",
                        "Job d'import introuvable : id=" + id
                ));
        return importJobMapper.toResponse(job);
    }

    @Transactional(readOnly = true)
    public PageResponse<ImportRejectionResponse> listRejections(Long jobId, int page, int size) {
        validatePagination(page, size, MAX_PAGE_SIZE);
        if (!importJobRepository.existsById(jobId)) {
            throw new ResourceNotFoundException(
                    "IMPORT_NOT_FOUND",
                    "Job d'import introuvable : id=" + jobId
            );
        }
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "id"));
        Page<ImportRejection> rejPage = importRejectionRepository.findByImportJobId(jobId, pageable);
        List<ImportRejectionResponse> items = rejPage.getContent().stream()
                .map(importJobMapper::toRejectionResponse)
                .toList();
        return new PageResponse<>(items, rejPage.getNumber(), rejPage.getSize(), rejPage.getTotalElements());
    }

    private static void validatePagination(int page, int size, int maxSize) {
        if (page < 0) {
            throw new BadRequestException("VALIDATION_ERROR", "Le paramètre page doit être >= 0.");
        }
        if (size < 1 || size > maxSize) {
            throw new BadRequestException(
                    "VALIDATION_ERROR",
                    "Le paramètre size doit être compris entre 1 et " + maxSize + "."
            );
        }
    }
}
