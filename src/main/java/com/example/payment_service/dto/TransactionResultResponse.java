package com.example.payment_service.dto;

import com.example.payment_service.entity.PaymentStatus;

import java.math.BigDecimal;

public class TransactionResultResponse {

    private Long paymentId;
    private Long orderId;
    private BigDecimal amount;
    private String currency;
    private String provider;
    private PaymentStatus status;
    private String transactionId;
    private String providerStatus;
    private String message;

    public TransactionResultResponse() {
    }

    public TransactionResultResponse(Long paymentId,
                                   Long orderId,
                                   BigDecimal amount,
                                   String currency,
                                   String provider,
                                   PaymentStatus status,
                                   String transactionId,
                                   String providerStatus,
                                   String message) {
        this.paymentId = paymentId;
        this.orderId = orderId;
        this.amount = amount;
        this.currency = currency;
        this.provider = provider;
        this.status = status;
        this.transactionId = transactionId;
        this.providerStatus = providerStatus;
        this.message = message;
    }

    public Long getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(Long paymentId) {
        this.paymentId = paymentId;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getProvider() {
        return provider;
    }

    public void setProvider(String provider) {
        this.provider = provider;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public void setStatus(PaymentStatus status) {
        this.status = status;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public void setTransactionId(String transactionId) {
        this.transactionId = transactionId;
    }

    public String getProviderStatus() {
        return providerStatus;
    }

    public void setProviderStatus(String providerStatus) {
        this.providerStatus = providerStatus;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }
}

