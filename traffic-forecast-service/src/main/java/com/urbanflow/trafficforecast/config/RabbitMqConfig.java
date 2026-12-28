package com.urbanflow.trafficforecast.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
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
    public static final String QUEUE_FORECAST_EVENTS = "urbanflow.forecast.events";
    public static final String QUEUE_DATA_EVENTS = "urbanflow.data.events";
    public static final String ROUTING_FORECAST_COMPLETED = "forecast.completed";
    public static final String ROUTING_FORECAST_FAILED = "forecast.failed";

    @Bean
    public TopicExchange urbanflowEventsExchange() {
        return new TopicExchange(EVENTS_EXCHANGE, true, false);
    }

    @Bean
    public Queue forecastEventsQueue() {
        return new Queue(QUEUE_FORECAST_EVENTS, true);
    }

    @Bean
    public Queue dataEventsQueue() {
        return new Queue(QUEUE_DATA_EVENTS, true);
    }

    @Bean
    public Binding forecastEventsBinding(Queue forecastEventsQueue, TopicExchange urbanflowEventsExchange) {
        return BindingBuilder.bind(forecastEventsQueue).to(urbanflowEventsExchange).with("forecast.*");
    }

    @Bean
    public Binding dataEventsBinding(Queue dataEventsQueue, TopicExchange urbanflowEventsExchange) {
        return BindingBuilder.bind(dataEventsQueue).to(urbanflowEventsExchange).with("data.*");
    }

    @Bean
    public MessageConverter jackson2JsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
