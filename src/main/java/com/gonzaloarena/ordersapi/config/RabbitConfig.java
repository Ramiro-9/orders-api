package com.gonzaloarena.ordersapi.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {
    public static final String EXCHANGE = "orders.events";
    public static final String QUEUE = "orders.events";

    @Bean
    TopicExchange ordersExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    Queue ordersEventsQueue() {
        return new Queue(QUEUE, true);
    }

    @Bean
    Binding ordersEventsBinding(Queue ordersEventsQueue, TopicExchange ordersExchange) {
        return BindingBuilder.bind(ordersEventsQueue).to(ordersExchange).with("orders.#");
    }
}