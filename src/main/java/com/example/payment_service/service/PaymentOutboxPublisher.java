
package com.example.payment_service.service;

import com.example.payment_service.entity.PaymentOutboxEvent;
import com.example.payment_service.kafka.PaymentProcessedEvent;
import com.example.payment_service.kafka.PaymentEventProducer;
import com.example.payment_service.repository.PaymentOutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class PaymentOutboxPublisher {

    private static final Logger log =
            LoggerFactory.getLogger(PaymentOutboxPublisher.class);

    private final PaymentOutboxEventRepository repository;
    private final PaymentEventProducer producer;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public PaymentOutboxPublisher(
            PaymentOutboxEventRepository repository,
            PaymentEventProducer producer,
            ObjectMapper objectMapper,
            PlatformTransactionManager transactionManager) {

        this.repository = repository;
        this.producer = producer;
        this.objectMapper = objectMapper;
        this.transactionTemplate =
                new TransactionTemplate(transactionManager);
    }

    @Scheduled(fixedDelay = 1000)
    public void publishPending() {

        List<PaymentOutboxEvent> events =
                repository.findTop100ByPublishedFalseOrderByCreatedAtAscIdAsc();

        for (PaymentOutboxEvent event : events) {

            try {
                String payload = lockAndGetPayload(event.getId());

                if (payload == null) {
                    continue;
                }

                PaymentProcessedEvent paymentEvent =
                        objectMapper.readValue(
                                payload,
                                PaymentProcessedEvent.class);

                // Publish outside the database transaction.
                producer.sendPaymentProcessedEvent(paymentEvent)
                        .get(10, TimeUnit.SECONDS);

                // Mark published only after Kafka acknowledges delivery.
                markPublished(event.getId());

                log.info(
                        "Payment outbox event published successfully. eventId={}, eventType={}, topic={}",
                        event.getEventId(),
                        event.getEventType(),
                        event.getTopic());

            } catch (Exception ex) {

                // Keep the event unpublished so the next scheduled
                // execution can retry it.
                log.error(
                        "Failed to publish payment outbox event. outboxId={}, eventId={}",
                        event.getId(),
                        event.getEventId(),
                        ex);
            }
        }
    }

    private String lockAndGetPayload(Long eventId) {

        return transactionTemplate.execute(status ->
                repository.findByIdForUpdate(eventId)
                        .filter(event -> !event.isPublished())
                        .map(PaymentOutboxEvent::getPayload)
                        .orElse(null));
    }

    private void markPublished(Long eventId) {

        transactionTemplate.executeWithoutResult(status -> {

            repository.findByIdForUpdate(eventId).ifPresent(event -> {

                if (!event.isPublished()) {

                    event.setPublished(true);
                    event.setPublishedAt(LocalDateTime.now());

                    repository.save(event);
                }
            });
        });
    }
}
