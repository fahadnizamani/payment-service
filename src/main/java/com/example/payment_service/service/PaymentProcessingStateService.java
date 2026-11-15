
package com.example.payment_service.service;

import com.example.payment_service.entity.Payment;
import com.example.payment_service.entity.PaymentStatus;
import com.example.payment_service.repository.PaymentRepository;
import jakarta.transaction.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentProcessingStateService {

    private static final Logger log =
            LoggerFactory.getLogger(PaymentProcessingStateService.class);

    private final PaymentRepository paymentRepository;

    public PaymentProcessingStateService(PaymentRepository paymentRepository) {
        this.paymentRepository = paymentRepository;
    }

    @Transactional
    public Payment claimForProcessing(Long paymentId, Long expectedUserId) {

        log.info(
                "Claiming payment for processing. paymentId={}",
                paymentId
        );

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Payment not found"
                ));

        log.info(
                "Payment state before claim. paymentId={}, status={}",
                paymentId,
                payment.getStatus()
        );

        if (!payment.getUserId().equals(expectedUserId)) {
            log.warn(
                    "Payment claim ownership mismatch. paymentId={}, expectedUserId={}, actualUserId={}",
                    paymentId,
                    expectedUserId,
                    payment.getUserId()
            );

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Payment does not belong to the authenticated user"
            );
        }

        if (payment.getStatus() != PaymentStatus.INITIATED) {
            log.warn(
                    "Payment cannot be claimed. paymentId={}, currentStatus={}",
                    paymentId,
                    payment.getStatus()
            );

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Payment is not eligible for processing"
            );
        }

        payment.setStatus(PaymentStatus.PROCESSING);

        Payment savedPayment = paymentRepository.saveAndFlush(payment);

        log.info(
                "Payment state transition completed. paymentId={}, oldStatus={}, newStatus={}",
                paymentId,
                PaymentStatus.INITIATED,
                savedPayment.getStatus()
        );

        return savedPayment;
    }

    @Transactional
    public Payment markSuccess(
            Long paymentId,
            String transactionId,
            String providerStatus) {

        log.info(
                "Persisting payment SUCCESS. paymentId={}, transactionId={}, providerStatus={}",
                paymentId,
                transactionId,
                providerStatus
        );

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Payment not found"
                ));

        log.info(
                "Payment state before SUCCESS update. paymentId={}, status={}",
                paymentId,
                payment.getStatus()
        );

        payment.setTransactionId(transactionId);
        payment.setProviderStatus(providerStatus);
        payment.setStatus(PaymentStatus.SUCCESS);

        Payment savedPayment = paymentRepository.saveAndFlush(payment);

        log.info(
                "Payment state transition completed. paymentId={}, oldStatus={}, newStatus={}, transactionId={}, providerStatus={}",
                paymentId,
                PaymentStatus.PROCESSING,
                savedPayment.getStatus(),
                savedPayment.getTransactionId(),
                savedPayment.getProviderStatus()
        );

        return savedPayment;
    }

    @Transactional
    public Payment markFailure(Long paymentId, String providerStatus) {

        log.info(
                "Persisting payment FAILED. paymentId={}, providerStatus={}",
                paymentId,
                providerStatus
        );

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Payment not found"
                ));

        log.info(
                "Payment state before FAILED update. paymentId={}, status={}",
                paymentId,
                payment.getStatus()
        );

        payment.setProviderStatus(providerStatus);
        payment.setStatus(PaymentStatus.FAILED);

        Payment savedPayment = paymentRepository.saveAndFlush(payment);

        log.info(
                "Payment state transition completed. paymentId={}, oldStatus={}, newStatus={}, providerStatus={}",
                paymentId,
                PaymentStatus.PROCESSING,
                savedPayment.getStatus(),
                savedPayment.getProviderStatus()
        );

        return savedPayment;
    }

    @Transactional
    public Payment markUnknown(Long paymentId) {

        log.warn(
                "Persisting payment UNKNOWN. paymentId={}",
                paymentId
        );

        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Payment not found"
                ));

        log.info(
                "Payment state before UNKNOWN update. paymentId={}, status={}",
                paymentId,
                payment.getStatus()
        );

        payment.setProviderStatus("UNKNOWN");
        payment.setStatus(PaymentStatus.UNKNOWN);

        Payment savedPayment = paymentRepository.saveAndFlush(payment);

        log.warn(
                "Payment state transition completed. paymentId={}, oldStatus={}, newStatus={}, providerStatus={}",
                paymentId,
                PaymentStatus.PROCESSING,
                savedPayment.getStatus(),
                savedPayment.getProviderStatus()
        );

        return savedPayment;
    }
}
