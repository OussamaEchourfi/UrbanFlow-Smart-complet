package com.urbanflow.trafficdata.config;

import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "urbanflow.events.enabled", havingValue = "true")
public class RabbitMqConfig {

    public static final String EVENTS_EXCHANGE = "urbanflow.events";
    public static final String ROUTING_DATA_IMPORTED = "data.imported";

    @Bean
    public TopicExchange urbanflowEventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public MessageConverter jackson2JsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
