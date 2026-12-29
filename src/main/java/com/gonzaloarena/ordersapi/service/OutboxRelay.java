package com.gonzaloarena.ordersapi.service;

import com.gonzaloarena.ordersapi.config.RabbitConfig;
import com.gonzaloarena.ordersapi.domain.OutboxMessage;
import com.gonzaloarena.ordersapi.repository.OutboxEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Component
public class OutboxRelay {
    private static final Logger logger = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository outbox;
    private final RabbitTemplate rabbitTemplate;

    public OutboxRelay(OutboxEventRepository outbox, RabbitTemplate rabbitTemplate) {
        this.outbox = outbox;
        this.rabbitTemplate = rabbitTemplate;
    }

    @Scheduled(fixedDelayString = "${orders.outbox.poll-interval-ms:1000}")
    @Transactional
    public void publishPending() {
        for (OutboxMessage message : outbox.lockPending(50)) {
            try {
                CorrelationData confirmation = new CorrelationData(UUID.randomUUID().toString());
                rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, message.routingKey(), message.payload(), confirmation);
                CorrelationData.Confirm result = confirmation.getFuture().get(5, TimeUnit.SECONDS);
                if (!result.isAck() || confirmation.getReturned() != null) {
                    throw new IllegalStateException("RabbitMQ did not accept outbox event " + message.id());
                }
                outbox.markPublished(message.id());
            } catch (Exception exception) {
                if (exception instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                logger.warn("Could not publish outbox event {}; it will be retried", message.id(), exception);
                break;
            }
        }
    }
}