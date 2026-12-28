package com.urbanflow.trafficforecast.event;

import com.urbanflow.trafficforecast.config.RabbitMqConfig;
import com.urbanflow.trafficforecast.exception.ConflictException;
import com.urbanflow.trafficforecast.service.ComparisonService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "urbanflow.events.enabled", havingValue = "true")
public class UrbanFlowEventListener {

    private static final Logger log = LoggerFactory.getLogger(UrbanFlowEventListener.class);

    private final ComparisonService comparisonService;

    public UrbanFlowEventListener(ComparisonService comparisonService) {
        this.comparisonService = comparisonService;
    }

    @RabbitListener(queues = RabbitMqConfig.QUEUE_FORECAST_EVENTS)
    public void onForecastEvent(ForecastEvent event) {
        log.info("Consumed RabbitMQ forecast event: predictionId={} status={} model={} sensorId={}",
                event.predictionId(), event.status(), event.modelType(), event.sensorId());
        if ("SUCCESS".equals(event.status()) && event.predictionId() != null) {
            try {
                comparisonService.comparePrediction(event.predictionId());
            } catch (ConflictException ex) {
                // Normal si l'instant est en fin de série (OBSERVATIONS_MISSING) : pas de ré-essai en boucle
                log.debug("Async comparison skipped for predictionId={}: {}", event.predictionId(), ex.getCode());
            } catch (RuntimeException ex) {
                log.warn("Async comparison error for predictionId={}: {}", event.predictionId(), ex.getMessage());
            }
        }
    }

    @RabbitListener(queues = RabbitMqConfig.QUEUE_DATA_EVENTS)
    public void onDataImportedEvent(DataImportedEvent event) {
        log.info("Consumed RabbitMQ data import event: jobId={} file={} status={} importedRows={} rejectedRows={}",
                event.jobId(), event.fileName(), event.status(), event.importedRows(), event.rejectedRows());
    }
}
