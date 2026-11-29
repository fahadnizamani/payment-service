
package com.example.payment_service.service;

import com.example.payment_service.dto.CreatePaymentRequest;
import com.example.payment_service.dto.PaymentAttemptResponse;
import com.example.payment_service.dto.ProcessPaymentRequest;
import com.example.payment_service.dto.SubmitPaymentRequest;
import com.example.payment_service.dto.TransactionResultResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentSubmissionService {

    private final PaymentAttemptService paymentAttemptService;
    private final PaymentProcessingService paymentProcessingService;

    public PaymentSubmissionService(
            PaymentAttemptService paymentAttemptService,
            PaymentProcessingService paymentProcessingService) {

        this.paymentAttemptService = paymentAttemptService;
        this.paymentProcessingService = paymentProcessingService;
    }

    public TransactionResultResponse submitPayment(
            SubmitPaymentRequest request,
            String authorizationHeader,
            String xUserEmail) {

        validateRequest(request);

        // Create the payment attempt only after the card
        // has been successfully tokenized by Braintree Hosted Fields.
        CreatePaymentRequest createRequest = new CreatePaymentRequest();
        createRequest.setOrderId(request.getOrderId());
        createRequest.setIdempotencyKey(request.getIdempotencyKey());

        PaymentAttemptResponse attempt =
                paymentAttemptService.createPaymentAttempt(
                        createRequest,
                        authorizationHeader,
                        xUserEmail);

        // The payment attempt has been persisted.
        // Now submit the nonce to the existing Braintree processing flow.
        ProcessPaymentRequest processRequest =
                new ProcessPaymentRequest();

        processRequest.setPaymentMethodNonce(
                request.getPaymentMethodNonce());

        return paymentProcessingService.processPayment(
                attempt.getId(),
                processRequest,
                authorizationHeader,
                xUserEmail);
    }

    private void validateRequest(SubmitPaymentRequest request) {

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Request body is required");
        }

        if (request.getOrderId() == null
                || request.getOrderId() <= 0) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "orderId must be a positive number");
        }

        if (!StringUtils.hasText(request.getIdempotencyKey())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "idempotencyKey is required");
        }

        if (request.getIdempotencyKey().length() > 100) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "idempotencyKey exceeds maximum length");
        }

        if (!StringUtils.hasText(request.getPaymentMethodNonce())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "paymentMethodNonce is required");
        }


    }

}
