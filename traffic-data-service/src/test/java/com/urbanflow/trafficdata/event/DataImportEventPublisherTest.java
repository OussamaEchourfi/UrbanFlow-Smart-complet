package com.urbanflow.trafficdata.event;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.urbanflow.trafficdata.config.RabbitMqConfig;
import com.urbanflow.trafficdata.entity.FileFormat;
import com.urbanflow.trafficdata.entity.ImportJob;
import com.urbanflow.trafficdata.entity.ImportStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class DataImportEventPublisherTest {

    @Test
    void publishImportCompleted_sendsEventToExchange() {
        RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
        DataImportEventPublisher publisher = new DataImportEventPublisher(rabbitTemplate);

        ImportJob job = new ImportJob("test.csv", FileFormat.CSV, ImportStatus.COMPLETED, Instant.now());
        job.setId(7L);
        job.setTotalRows(100);
        job.setImportedRows(98);
        job.setRejectedRows(2);
        job.setFinishedAt(Instant.now());

        publisher.publishImportCompleted(job);

        ArgumentCaptor<DataImportedEvent> captor = ArgumentCaptor.forClass(DataImportedEvent.class);
        verify(rabbitTemplate).convertAndSend(
                eq(RabbitMqConfig.EVENTS_EXCHANGE),
                eq(RabbitMqConfig.ROUTING_DATA_IMPORTED),
                captor.capture()
        );
        assertThat(captor.getValue().fileName()).isEqualTo("test.csv");
        assertThat(captor.getValue().importedRows()).isEqualTo(98);
        assertThat(captor.getValue().rejectedRows()).isEqualTo(2);
        assertThat(captor.getValue().status()).isEqualTo("COMPLETED");
    }
}
