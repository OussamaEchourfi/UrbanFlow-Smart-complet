package com.urbanflow.trafficforecast.event;

import com.urbanflow.trafficforecast.config.RabbitMqConfig;
import com.urbanflow.trafficforecast.entity.Prediction;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "urbanflow.events.enabled", havingValue = "true")
public class ForecastEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(ForecastEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public ForecastEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publishForecastOutcome(Prediction prediction) {
        String routingKey = "SUCCESS".equals(prediction.getStatus().name())
                ? RabbitMqConfig.ROUTING_FORECAST_COMPLETED
                : RabbitMqConfig.ROUTING_FORECAST_FAILED;
        ForecastEvent event = new ForecastEvent(
                prediction.getId(),
                prediction.getSensorId(),
                prediction.getModelType().name(),
                prediction.getModelVersion(),
                prediction.getStatus().name(),
                prediction.getErrorCode(),
                prediction.getLatencyMs(),
                Instant.now()
        );
        try {
            rabbitTemplate.convertAndSend(RabbitMqConfig.EVENTS_EXCHANGE, routingKey, event);
            log.info("Published RabbitMQ event {} for predictionId={} sensorId={}",
                    routingKey, prediction.getId(), prediction.getSensorId());
        } catch (AmqpException ex) {
            log.warn("Failed to publish RabbitMQ event {} for predictionId={}: {}",
                    routingKey, prediction.getId(), ex.getMessage());
        }
    }
}
