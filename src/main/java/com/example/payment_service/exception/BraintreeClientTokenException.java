package com.example.payment_service.exception;

public class BraintreeClientTokenException extends RuntimeException {

    public BraintreeClientTokenException(String message) {
        super(message);
    }

    public BraintreeClientTokenException(String message, Throwable cause) {
        super(message, cause);
    }
}
