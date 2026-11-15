
package com.example.payment_service.service;

import com.example.payment_service.client.OrderServiceClient;
import com.example.payment_service.dto.CreatePaymentRequest;
import com.example.payment_service.dto.OrderServiceResponse;
import com.example.payment_service.dto.PaymentAttemptResponse;
import com.example.payment_service.entity.Payment;
import com.example.payment_service.entity.PaymentStatus;
import com.example.payment_service.repository.PaymentRepository;
import jakarta.transaction.Transactional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Optional;

@Service
public class PaymentAttemptService {

    private static final String CAD = "CAD";
    private static final String BRAINTREE = "BRAINTREE";
    private static final String PENDING_PAYMENT = "PENDING_PAYMENT";

    private final PaymentRepository paymentRepository;
    private final OrderServiceClient orderServiceClient;

    public PaymentAttemptService(
            PaymentRepository paymentRepository,
            OrderServiceClient orderServiceClient) {
        this.paymentRepository = paymentRepository;
        this.orderServiceClient = orderServiceClient;
    }

    @Transactional
    public PaymentAttemptResponse createPaymentAttempt(
            CreatePaymentRequest request,
            String authorizationHeader,
            String xUserEmail) {

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Request body is required");
        }

        if (request.getOrderId() == null || request.getOrderId() <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "orderId must be a positive number");
        }

        if (request.getIdempotencyKey() == null
                || request.getIdempotencyKey().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "idempotencyKey is required");
        }

        if (request.getIdempotencyKey().length() > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "idempotencyKey exceeds maximum length");
        }

        if (authorizationHeader == null
                || !authorizationHeader.startsWith("Bearer ")) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Missing or invalid Authorization header");
        }

        if (xUserEmail == null || xUserEmail.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED, "Missing X-User-Email header");
        }

        // Step 1: Retrieve trusted order details.
        OrderServiceResponse order = orderServiceClient.getOrder(
                request.getOrderId(),
                authorizationHeader,
                xUserEmail
        );

        if (order == null
                || order.getId() == null
                || !order.getId().equals(request.getOrderId())) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "Order not found");
        }

        if (order.getUserId() == null) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Unauthorized order access");
        }

        if (order.getTotalAmount() == null
                || order.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Invalid order amount");
        }

        // Step 2: Check idempotency before validating order status.
        String idempotencyKey = request.getIdempotencyKey().trim();

        Optional<Payment> existingByKey =
                paymentRepository.findByIdempotencyKey(idempotencyKey);

        if (existingByKey.isPresent()) {
            Payment existing = existingByKey.get();

            if (existing.getOrderId().equals(order.getId())
                    && existing.getUserId().equals(order.getUserId())) {
                return toResponse(existing);
            }

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Idempotency key already used for another order or user");
        }

        // Step 3: Validate order status for a new payment attempt.
        if (!PENDING_PAYMENT.equals(order.getStatus())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Order is not pending payment");
        }

        // Step 4: Create payment attempt.
        Payment payment = new Payment();
        payment.setOrderId(order.getId());
        payment.setUserId(order.getUserId());
        payment.setAmount(order.getTotalAmount());
        payment.setCurrency(CAD);
        payment.setProvider(BRAINTREE);
        payment.setIdempotencyKey(idempotencyKey);
        payment.setStatus(PaymentStatus.INITIATED);

        // Step 5: Persist payment attempt.
        try {
            Payment saved = paymentRepository.saveAndFlush(payment);
            return toResponse(saved);

        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Payment attempt with this idempotency key is already being processed. Retry using the same idempotency key."
            );
        }
    }

    private PaymentAttemptResponse toResponse(Payment payment) {
        return new PaymentAttemptResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getProvider(),
                payment.getStatus().name(),
                payment.getCreatedAt()
        );
    }
}
