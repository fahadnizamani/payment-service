package com.example.payment_service.client;

import com.example.payment_service.dto.OrderServiceResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

@Component
public class OrderServiceClient {

    private final RestClient restClient;

    public OrderServiceClient(@Qualifier("loadBalancedRestClientBuilder") RestClient.Builder builder) {
        this.restClient = builder
                .baseUrl("http://ORDER-SERVICE")
                .build();
    }

    public OrderServiceResponse getOrder(Long orderId, String authorizationHeader, String xUserEmail) {
        try {
            return restClient.get()
                    .uri("/api/orders/{orderId}", orderId)
                    .header("Authorization", authorizationHeader)
                    .header("X-User-Email", xUserEmail)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 401) {
                            throw new ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED,
                                    "Invalid or expired JWT");
                        }
                        if (status == 403) {
                            throw new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN,
                                    "Unauthorized order access");
                        }
                        if (status == 404) {
                            throw new ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,
                                    "Order not found");
                        }
                        throw new ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,
                                "Order request rejected");
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
                        throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                                "Order Service unavailable");
                    })
                    .body(OrderServiceResponse.class);
        } catch (RestClientException ex) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Order Service unavailable");
        }
    }

    public void beginPaymentStart(Long orderId, String authorizationHeader, String xUserEmail) {
        try {
            restClient.post()
                    .uri("/api/checkout-sessions/orders/{orderId}/payment-start", orderId)
                    .header("Authorization", authorizationHeader)
                    .header("X-User-Email", xUserEmail)
                    .retrieve()
                    .onStatus(HttpStatusCode::is4xxClientError, (request, response) -> {
                        throw new ResponseStatusException(
                                response.getStatusCode().value() == 409
                                        ? org.springframework.http.HttpStatus.CONFLICT
                                        : org.springframework.http.HttpStatus.BAD_REQUEST,
                                "Checkout session is not eligible for payment"
                        );
                    })
                    .onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
                        throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                                "Order Service unavailable");
                    })
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Order Service unavailable");
        }
    }

    public void finishPaymentStart(Long orderId, String authorizationHeader, String xUserEmail) {
        try {
            restClient.post()
                    .uri("/api/checkout-sessions/orders/{orderId}/payment-stop", orderId)
                    .header("Authorization", authorizationHeader)
                    .header("X-User-Email", xUserEmail)
                    .retrieve()
                    .onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
                        throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                                "Order Service unavailable");
                    })
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            throw new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,
                    "Order Service unavailable");
        }
    }
}
