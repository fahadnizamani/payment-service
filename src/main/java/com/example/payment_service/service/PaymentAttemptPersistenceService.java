
package com.example.payment_service.service;

import com.example.payment_service.dto.OrderServiceResponse;
import com.example.payment_service.dto.PaymentAttemptResponse;
import com.example.payment_service.entity.Payment;
import com.example.payment_service.entity.PaymentStatus;
import com.example.payment_service.repository.PaymentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class PaymentAttemptPersistenceService {

    private static final String CAD = "CAD";
    private static final String BRAINTREE = "BRAINTREE";

    private final PaymentRepository paymentRepository;

    public PaymentAttemptPersistenceService(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Transactional
    public PaymentAttemptResponse createPaymentAttempt(
            OrderServiceResponse order,
            String idempotencyKey) {

        List<Payment> lockedAttempts =
                paymentRepository.findByOrderIdForUpdate(order.getId());

        if (!lockedAttempts.isEmpty()) {
            Payment latest = lockedAttempts.get(0);

            if (latest.getStatus() == PaymentStatus.INITIATED
                    || latest.getStatus() == PaymentStatus.PROCESSING
                    || latest.getStatus() == PaymentStatus.UNKNOWN) {

                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "An unresolved payment attempt already exists for this order");
            }

            if (latest.getStatus() == PaymentStatus.SUCCESS) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Payment already succeeded for this order");
            }
        }

        Payment payment = new Payment();
        payment.setOrderId(order.getId());
        payment.setUserId(order.getUserId());
        payment.setAmount(order.getTotalAmount());
        payment.setCurrency(CAD);
        payment.setProvider(BRAINTREE);
        payment.setIdempotencyKey(idempotencyKey);
        payment.setStatus(PaymentStatus.INITIATED);

        Payment saved = paymentRepository.saveAndFlush(payment);

        return toResponse(saved);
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
