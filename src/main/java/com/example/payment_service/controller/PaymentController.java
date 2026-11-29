
package com.example.payment_service.controller;

import com.example.payment_service.dto.ClientTokenResponse;
import com.example.payment_service.dto.CreatePaymentRequest;
import com.example.payment_service.dto.PaymentAttemptResponse;
import com.example.payment_service.dto.ProcessPaymentRequest;
import com.example.payment_service.dto.SubmitPaymentRequest;
import com.example.payment_service.dto.TransactionResultResponse;
import com.example.payment_service.service.BraintreeClientTokenService;
import com.example.payment_service.service.PaymentAttemptService;
import com.example.payment_service.service.PaymentProcessingService;
import com.example.payment_service.service.PaymentSubmissionService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final BraintreeClientTokenService braintreeClientTokenService;
    private final PaymentAttemptService paymentAttemptService;
    private final PaymentProcessingService paymentProcessingService;
    private final PaymentSubmissionService paymentSubmissionService;

    public PaymentController(
            BraintreeClientTokenService braintreeClientTokenService,
            PaymentAttemptService paymentAttemptService,
            PaymentProcessingService paymentProcessingService,
            PaymentSubmissionService paymentSubmissionService) {

        this.braintreeClientTokenService = braintreeClientTokenService;
        this.paymentAttemptService = paymentAttemptService;
        this.paymentProcessingService = paymentProcessingService;
        this.paymentSubmissionService = paymentSubmissionService;
    }

    @PostMapping("/client-token")
    public ResponseEntity<ClientTokenResponse> generateClientToken() {

        String clientToken =
                braintreeClientTokenService.generateClientToken();

        return ResponseEntity.ok(
                new ClientTokenResponse(clientToken));
    }

    @PostMapping
    public ResponseEntity<PaymentAttemptResponse> createPaymentAttempt(
            @RequestBody CreatePaymentRequest request,
            @RequestHeader(value = "Authorization", required = false)
            String authorizationHeader,
            @RequestHeader(value = "X-User-Email", required = false)
            String xUserEmail) {

        validateAuthentication(
                authorizationHeader,
                xUserEmail);

        PaymentAttemptResponse response =
                paymentAttemptService.createPaymentAttempt(
                        request,
                        authorizationHeader,
                        xUserEmail);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @PostMapping("/submit")
    public ResponseEntity<TransactionResultResponse> submitPayment(
            @RequestBody SubmitPaymentRequest request,
            @RequestHeader(value = "Authorization", required = false)
            String authorizationHeader,
            @RequestHeader(value = "X-User-Email", required = false)
            String xUserEmail) {

        validateAuthentication(
                authorizationHeader,
                xUserEmail);

        TransactionResultResponse response =
                paymentSubmissionService.submitPayment(
                        request,
                        authorizationHeader,
                        xUserEmail);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/{paymentId}/process")
    public ResponseEntity<TransactionResultResponse> processPayment(
            @PathVariable Long paymentId,
            @RequestBody ProcessPaymentRequest request,
            @RequestHeader(value = "Authorization", required = false)
            String authorizationHeader,
            @RequestHeader(value = "X-User-Email", required = false)
            String xUserEmail) {

        validateAuthentication(
                authorizationHeader,
                xUserEmail);

        TransactionResultResponse response =
                paymentProcessingService.processPayment(
                        paymentId,
                        request,
                        authorizationHeader,
                        xUserEmail);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/orders/{orderId}/latest")
    public ResponseEntity<PaymentAttemptResponse> getLatestPaymentAttempt(
            @PathVariable Long orderId,
            @RequestHeader(value = "Authorization", required = false)
            String authorizationHeader,
            @RequestHeader(value = "X-User-Email", required = false)
            String xUserEmail) {

        validateAuthentication(
                authorizationHeader,
                xUserEmail);

        return ResponseEntity.ok(
                paymentAttemptService.getLatestPaymentAttempt(
                        orderId,
                        authorizationHeader,
                        xUserEmail));
    }

    private void validateAuthentication(
            String authorizationHeader,
            String xUserEmail) {

        if (authorizationHeader == null
                || authorizationHeader.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authorization header is required");
        }

        if (xUserEmail == null || xUserEmail.isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "X-User-Email header is required");
        }
    }
}
