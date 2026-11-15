
package com.example.payment_service.controller;

import com.example.payment_service.exception.BraintreeClientTokenException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(BraintreeClientTokenException.class)
    public ResponseEntity<Map<String, String>> handleBraintreeClientTokenException(
            BraintreeClientTokenException ex) {

        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Map.of(
                        "error",
                        "Unable to generate client token at this time."
                ));
    }
}
