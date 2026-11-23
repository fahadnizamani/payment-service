
package com.example.payment_service.service;

import com.example.payment_service.client.OrderServiceClient;
import com.example.payment_service.dto.CreatePaymentRequest;
import com.example.payment_service.dto.OrderServiceResponse;
import com.example.payment_service.dto.PaymentAttemptResponse;
import com.example.payment_service.entity.Payment;
import com.example.payment_service.repository.PaymentRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

@Service
public class PaymentAttemptService {

    private static final String PENDING_PAYMENT = "PENDING_PAYMENT";

    private final PaymentRepository paymentRepository;
    private final OrderServiceClient orderServiceClient;
    private final PaymentAttemptPersistenceService persistenceService;

    public PaymentAttemptService(
            PaymentRepository paymentRepository,
            OrderServiceClient orderServiceClient,
            PaymentAttemptPersistenceService persistenceService) {

        this.paymentRepository = paymentRepository;
        this.orderServiceClient = orderServiceClient;
        this.persistenceService = persistenceService;
    }

    public PaymentAttemptResponse createPaymentAttempt(
            CreatePaymentRequest request,
            String authorizationHeader,
            String xUserEmail) {

        validateRequest(request, authorizationHeader, xUserEmail);

        OrderServiceResponse order = orderServiceClient.getOrder(
                request.getOrderId(),
                authorizationHeader,
                xUserEmail);

        validateOrder(order, request.getOrderId());

        String idempotencyKey = request.getIdempotencyKey().trim();

        // Recover an existing payment attempt for the same idempotency key.
        Optional<Payment> existingByKey =
                paymentRepository.findByIdempotencyKey(idempotencyKey);

        if (existingByKey.isPresent()) {

            Payment existing = existingByKey.get();

            if (existing.getOrderId().equals(order.getId())
                    && existing.getUserId().equals(order.getUserId())) {

                // Repairs a missing ORDER_CREATED outbox event if an earlier
                // request persisted the payment but failed before finish.
                orderServiceClient.finishPaymentStart(
                        order.getId(),
                        authorizationHeader,
                        xUserEmail);

                return toResponse(existing);
            }

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Idempotency key already used for another order or user");
        }

        if (!PENDING_PAYMENT.equals(order.getStatus())
                || !Boolean.TRUE.equals(order.getCheckoutSessionEligible())) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Checkout session or order is not eligible for payment");
        }

        orderServiceClient.beginPaymentStart(
                order.getId(),
                authorizationHeader,
                xUserEmail);

        try {
            try {
                // This separate Spring bean commits the payment attempt
                // before finishPaymentStart() is called.
                return persistenceService.createPaymentAttempt(
                        order,
                        idempotencyKey);

            } catch (DataIntegrityViolationException ex) {

                // The persistence transaction has rolled back before
                // looking up the competing idempotent request.
                Optional<Payment> duplicate =
                        paymentRepository.findByIdempotencyKey(idempotencyKey);

                if (duplicate.isPresent()) {

                    Payment existing = duplicate.get();

                    if (existing.getOrderId().equals(order.getId())
                            && existing.getUserId().equals(order.getUserId())) {

                        return toResponse(existing);
                    }
                }

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Payment attempt conflicts with an existing unresolved or successful payment",
                        ex);
            }

        } finally {
            // Order Service checks Payment Service for a persisted attempt.
            // If none exists, it clears the in-progress flag without
            // creating an ORDER_CREATED event.
            orderServiceClient.finishPaymentStart(
                    order.getId(),
                    authorizationHeader,
                    xUserEmail);
        }
    }

    public PaymentAttemptResponse getLatestPaymentAttempt(
            Long orderId,
            String authorizationHeader,
            String xUserEmail) {

        if (orderId == null || orderId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "orderId must be a positive number");
        }

        OrderServiceResponse order = orderServiceClient.getOrder(
                orderId,
                authorizationHeader,
                xUserEmail);

        validateOrder(order, orderId);

        return paymentRepository.findByOrderIdLatest(orderId)
                .stream()
                .findFirst()
                .map(this::toResponse)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "No payment attempt found"));
    }

    private void validateRequest(
            CreatePaymentRequest request,
            String authorizationHeader,
            String xUserEmail) {

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Request body is required");
        }

        if (request.getOrderId() == null || request.getOrderId() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "orderId must be a positive number");
        }

        if (request.getIdempotencyKey() == null
                || request.getIdempotencyKey().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "idempotencyKey is required");
        }

        if (request.getIdempotencyKey().length() > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "idempotencyKey exceeds maximum length");
        }

        if (authorizationHeader == null
                || !authorizationHeader.startsWith("Bearer ")) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Missing or invalid Authorization header");
        }

        if (xUserEmail == null || xUserEmail.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Missing X-User-Email header");
        }
    }

    private void validateOrder(
            OrderServiceResponse order,
            Long orderId) {

        if (order == null
                || order.getId() == null
                || !order.getId().equals(orderId)
                || order.getUserId() == null) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Order not found");
        }

        if (order.getTotalAmount() == null
                || order.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Invalid order amount");
        }
    }

    private PaymentAttemptResponse toResponse(Payment payment) {

        PaymentAttemptResponse response = new PaymentAttemptResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getProvider(),
                payment.getStatus().name(),
                payment.getCreatedAt());

        response.setProviderStatus(payment.getProviderStatus());

        return response;
    }
}
