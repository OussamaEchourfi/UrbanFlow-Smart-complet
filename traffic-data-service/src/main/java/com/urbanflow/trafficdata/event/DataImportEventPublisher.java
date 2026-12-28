package com.urbanflow.trafficdata.event;

import com.urbanflow.trafficdata.config.RabbitMqConfig;
import com.urbanflow.trafficdata.entity.ImportJob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "urbanflow.events.enabled", havingValue = "true")
public class DataImportEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(DataImportEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public DataImportEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publishImportCompleted(ImportJob job) {
        DataImportedEvent event = new DataImportedEvent(
                job.getId(),
                job.getFileName(),
                job.getFormat().name(),
                job.getStatus().name(),
                job.getTotalRows(),
                job.getImportedRows(),
                job.getRejectedRows(),
                job.getFinishedAt()
        );
        try {
            rabbitTemplate.convertAndSend(
                    RabbitMqConfig.EVENTS_EXCHANGE,
                    RabbitMqConfig.ROUTING_DATA_IMPORTED,
                    event
            );
            log.info("Published RabbitMQ event {} for jobId={} importedRows={}",
                    RabbitMqConfig.ROUTING_DATA_IMPORTED, job.getId(), job.getImportedRows());
        } catch (AmqpException ex) {
            log.warn("Failed to publish RabbitMQ event for jobId={}: {}", job.getId(), ex.getMessage());
        }
    }
}
