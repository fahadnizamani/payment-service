package com.example.payment_service.service;

import com.braintreegateway.BraintreeGateway;
import com.braintreegateway.Result;
import com.braintreegateway.Transaction;
import com.braintreegateway.TransactionRequest;
import com.braintreegateway.exceptions.AuthorizationException;
import com.braintreegateway.exceptions.BraintreeException;
import com.example.payment_service.client.OrderServiceClient;
import com.example.payment_service.dto.OrderServiceResponse;
import com.example.payment_service.dto.ProcessPaymentRequest;
import com.example.payment_service.dto.TransactionResultResponse;
import com.example.payment_service.entity.Payment;
import com.example.payment_service.entity.PaymentStatus;
import com.example.payment_service.repository.PaymentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentProcessingService {

    private static final Logger log =
            LoggerFactory.getLogger(PaymentProcessingService.class);

    private final PaymentRepository paymentRepository;
    private final PaymentProcessingStateService paymentProcessingStateService;
    private final OrderServiceClient orderServiceClient;
    private final BraintreeGateway braintreeGateway;
    private final String merchantAccountId;

    public PaymentProcessingService(
            PaymentRepository paymentRepository,
            PaymentProcessingStateService paymentProcessingStateService,
            OrderServiceClient orderServiceClient,
            ObjectProvider<BraintreeGateway> braintreeGatewayProvider,
            @Value("${braintree.merchant-account-id:}") String merchantAccountId) {

        this.paymentRepository = paymentRepository;
        this.paymentProcessingStateService = paymentProcessingStateService;
        this.orderServiceClient = orderServiceClient;
        this.braintreeGateway = braintreeGatewayProvider.getIfAvailable();
        this.merchantAccountId = merchantAccountId;
    }

    public TransactionResultResponse processPayment(
            Long paymentId,
            ProcessPaymentRequest request,
            String authorizationHeader,
            String xUserEmail) {

        log.info("Payment processing started. paymentId={}", paymentId);

        validateAuthentication(authorizationHeader, xUserEmail);

        if (paymentId == null || paymentId <= 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "paymentId must be a positive number"
            );
        }

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Request body is required"
            );
        }

        if (!StringUtils.hasText(request.getPaymentMethodNonce())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "paymentMethodNonce is required"
            );
        }

        if (braintreeGateway == null) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Braintree is not configured"
            );
        }

        // Ordinary non-locking lookup.
        Payment payment = paymentRepository.findByIdWithoutLock(paymentId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Payment not found"
                ));

        log.info(
                "Payment loaded. paymentId={}, orderId={}, userId={}, amount={}, currency={}, status={}",
                payment.getId(),
                payment.getOrderId(),
                payment.getUserId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getStatus()
        );

        // Verify ownership through Order Service.
        OrderServiceResponse order = orderServiceClient.getOrder(
                payment.getOrderId(),
                authorizationHeader,
                xUserEmail
        );

        if (order == null
                || order.getUserId() == null
                || !order.getUserId().equals(payment.getUserId())) {

            log.warn(
                    "Payment ownership validation failed. paymentId={}, orderId={}",
                    paymentId,
                    payment.getOrderId()
            );

            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Payment does not belong to the authenticated user"
            );
        }

        if (payment.getStatus() == PaymentStatus.PROCESSING) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Payment is already being processed"
            );
        }

        if (payment.getStatus() == PaymentStatus.SUCCESS) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Payment already succeeded"
            );
        }

        if (payment.getStatus() == PaymentStatus.FAILED
                || payment.getStatus() == PaymentStatus.UNKNOWN) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Payment cannot be resubmitted without reconciliation"
            );
        }

        // Acquire the database lock and commit PROCESSING
        // before making the external Braintree request.
        Payment claimedPayment =
                paymentProcessingStateService.claimForProcessing(
                        paymentId,
                        payment.getUserId()
                );

        log.info(
                "Payment claimed for processing. paymentId={}, status={}",
                claimedPayment.getId(),
                claimedPayment.getStatus()
        );

        try {
            TransactionRequest transactionRequest = new TransactionRequest()
                    .amount(claimedPayment.getAmount())
                    .paymentMethodNonce(request.getPaymentMethodNonce());

            if (StringUtils.hasText(merchantAccountId)) {
                transactionRequest.merchantAccountId(merchantAccountId);
            }

            transactionRequest.options().submitForSettlement(true);

            log.info(
                    "Submitting Braintree sale request. paymentId={}, amount={}, currency={}, merchantAccountConfigured={}",
                    claimedPayment.getId(),
                    claimedPayment.getAmount(),
                    claimedPayment.getCurrency(),
                    StringUtils.hasText(merchantAccountId)
            );

            // External API call: intentionally outside a DB transaction.
            Result<Transaction> result =
                    braintreeGateway.transaction().sale(transactionRequest);

            log.info(
                    "Braintree sale response received. paymentId={}, resultPresent={}, success={}",
                    claimedPayment.getId(),
                    result != null,
                    result != null && result.isSuccess()
            );

            /*
             * SUCCESSFUL TRANSACTION
             *
             * Important:
             * Braintree's Result.getTarget() returns the successful
             * transaction. Do not use getTransaction() here.
             */
            if (result != null && result.isSuccess()) {

                Transaction transaction = result.getTarget();

                if (transaction == null) {
                    log.error(
                            "Braintree reported success but returned a null target. Payment outcome is uncertain. paymentId={}",
                            claimedPayment.getId()
                    );

                    Payment updatedPayment =
                            paymentProcessingStateService.markUnknown(
                                    claimedPayment.getId()
                            );

                    return buildResponse(
                            updatedPayment,
                            "Payment outcome is being verified. Please do not submit another payment yet."
                    );
                }

                String providerStatus = transaction.getStatus() == null
                        ? "SUCCESS"
                        : transaction.getStatus().toString();

                log.info(
                        "Braintree transaction successful. paymentId={}, transactionId={}, providerStatus={}",
                        claimedPayment.getId(),
                        transaction.getId(),
                        providerStatus
                );

                Payment updatedPayment =
                        paymentProcessingStateService.markSuccess(
                                claimedPayment.getId(),
                                transaction.getId(),
                                providerStatus,
                                order.getCheckoutSessionId());

                log.info(
                        "Successful payment persisted. paymentId={}, transactionId={}, status={}",
                        updatedPayment.getId(),
                        updatedPayment.getTransactionId(),
                        updatedPayment.getStatus()
                );

                return buildResponse(
                        updatedPayment,
                        "Payment processed successfully."
                );
            }

            /*
             * UNSUCCESSFUL TRANSACTION
             *
             * For unsuccessful results, inspect getTransaction()
             * to determine the provider's transaction status.
             */
            if (result != null && result.getTransaction() != null) {

                Transaction transaction = result.getTransaction();

                String providerStatus = transaction.getStatus() == null
                        ? null
                        : transaction.getStatus().toString();

                log.warn(
                        "Braintree returned an unsuccessful transaction. paymentId={}, transactionId={}, providerStatus={}",
                        claimedPayment.getId(),
                        transaction.getId(),
                        providerStatus
                );

                // Missing or ambiguous status must not be treated
                // as a definite card decline.
                if (!StringUtils.hasText(providerStatus)
                        || "UNKNOWN".equalsIgnoreCase(providerStatus)) {

                    Payment updatedPayment =
                            paymentProcessingStateService.markUnknown(
                                    claimedPayment.getId()
                            );

                    return buildResponse(
                            updatedPayment,
                            "Payment outcome is being verified. Please do not submit another payment yet."
                    );
                }

                // Braintree returned a definite unsuccessful status.
                Payment updatedPayment =
                        paymentProcessingStateService.markFailure(
                                claimedPayment.getId(),
                                providerStatus
                        );

                log.warn(
                        "Failed payment persisted. paymentId={}, providerStatus={}",
                        updatedPayment.getId(),
                        updatedPayment.getProviderStatus()
                );

                return buildResponse(
                        updatedPayment,
                        "Payment was declined or failed. Please try another payment method."
                );
            }

            // No transaction object and no successful result:
            // outcome cannot be confirmed.
            log.error(
                    "Braintree returned no transaction object and no successful result. Payment outcome is uncertain. paymentId={}",
                    claimedPayment.getId()
            );

            Payment updatedPayment =
                    paymentProcessingStateService.markUnknown(
                            claimedPayment.getId()
                    );

            return buildResponse(
                    updatedPayment,
                    "Payment outcome is being verified. Please do not submit another payment yet."
            );

        } catch (AuthorizationException ex) {

            log.error(
                    "Braintree authorization exception. paymentId={}, error={}",
                    claimedPayment.getId(),
                    ex.getMessage(),
                    ex
            );

            // Do not misrepresent a provider authorization problem
            // as a card decline.
            paymentProcessingStateService.markUnknown(
                    claimedPayment.getId()
            );

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment could not be confirmed because of a payment provider authorization issue. Please do not submit another payment yet."
            );

        } catch (BraintreeException ex) {

            log.error(
                    "Braintree exception during transaction processing. paymentId={}, error={}",
                    claimedPayment.getId(),
                    ex.getMessage(),
                    ex
            );

            // The provider may have received the transaction request.
            // Do not automatically retry an uncertain transaction.
            paymentProcessingStateService.markUnknown(
                    claimedPayment.getId()
            );

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment outcome is being verified. Please do not submit another payment yet."
            );

        } catch (RuntimeException ex) {

            log.error(
                    "Unexpected exception during payment processing. paymentId={}, error={}",
                    claimedPayment.getId(),
                    ex.getMessage(),
                    ex
            );

            // Conservative handling for unexpected failures after
            // the payment was claimed.
            paymentProcessingStateService.markUnknown(
                    claimedPayment.getId()
            );

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Payment outcome is being verified. Please do not submit another payment yet."
            );
        }
    }

    private TransactionResultResponse buildResponse(
            Payment payment,
            String message) {

        return new TransactionResultResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getProvider(),
                payment.getStatus(),
                payment.getTransactionId(),
                payment.getProviderStatus(),
                message
        );
    }

    private void validateAuthentication(
            String authorizationHeader,
            String xUserEmail) {

        if (authorizationHeader == null
                || !authorizationHeader.startsWith("Bearer ")) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Authorization header is required"
            );
        }

        if (!StringUtils.hasText(xUserEmail)) {
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "X-User-Email header is required"
            );
        }
    }
}
