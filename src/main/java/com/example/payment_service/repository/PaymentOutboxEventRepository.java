package com.example.payment_service.repository;

import com.example.payment_service.entity.PaymentOutboxEvent;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface PaymentOutboxEventRepository extends JpaRepository<PaymentOutboxEvent, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM PaymentOutboxEvent e WHERE e.id = :eventId")
    java.util.Optional<PaymentOutboxEvent> findByIdForUpdate(@org.springframework.data.repository.query.Param("eventId") Long eventId);

    List<PaymentOutboxEvent> findTop100ByPublishedFalseOrderByCreatedAtAscIdAsc();
}
