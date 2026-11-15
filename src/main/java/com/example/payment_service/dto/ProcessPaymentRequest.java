package com.example.payment_service.dto;

public class ProcessPaymentRequest {

    private String paymentMethodNonce;

    public ProcessPaymentRequest() {
    }

    public String getPaymentMethodNonce() {
        return paymentMethodNonce;
    }

    public void setPaymentMethodNonce(String paymentMethodNonce) {
        this.paymentMethodNonce = paymentMethodNonce;
    }
}

