package com.example.payment_service.config;

import com.braintreegateway.BraintreeGateway;
import com.braintreegateway.Environment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.util.Locale;

@Configuration
@ConditionalOnProperty(prefix = "braintree", name = "enabled", havingValue = "true")
public class BraintreeConfig {

    private final String environment;
    private final String merchantId;
    private final String publicKey;
    private final String privateKey;

    public BraintreeConfig(
            @Value("${braintree.environment}") String environment,
            @Value("${braintree.merchant-id}") String merchantId,
            @Value("${braintree.public-key}") String publicKey,
            @Value("${braintree.private-key}") String privateKey) {
        this.environment = environment;
        this.merchantId = merchantId;
        this.publicKey = publicKey;
        this.privateKey = privateKey;
    }

    @Bean
    public BraintreeGateway braintreeGateway() {
        requireText("merchantId", merchantId);
        requireText("publicKey", publicKey);
        requireText("privateKey", privateKey);

        Environment braintreeEnvironment = resolveEnvironment(environment);
        return new BraintreeGateway(braintreeEnvironment, merchantId, publicKey, privateKey);
    }

    private Environment resolveEnvironment(String configuredEnvironment) {
        String normalizedValue = configuredEnvironment == null ? "" : configuredEnvironment.trim();
        if (!StringUtils.hasText(normalizedValue)) {
            throw new IllegalStateException("Braintree environment must not be blank when Braintree is enabled.");
        }

        String upperCaseValue = normalizedValue.toUpperCase(Locale.ROOT);
        if ("SANDBOX".equals(upperCaseValue)) {
            return Environment.SANDBOX;
        }
        if ("PRODUCTION".equals(upperCaseValue)) {
            return Environment.PRODUCTION;
        }
        if ("DEVELOPMENT".equals(upperCaseValue)) {
            return Environment.DEVELOPMENT;
        }
        if ("QA".equals(upperCaseValue)) {
            return Environment.QA;
        }

        throw new IllegalStateException(
                "Unsupported Braintree environment: " + normalizedValue + ". Supported values are SANDBOX, PRODUCTION, DEVELOPMENT, and QA."
        );
    }

    private void requireText(String fieldName, String value) {
        if (!StringUtils.hasText(value)) {
            throw new IllegalStateException("Braintree " + fieldName + " must not be blank when Braintree is enabled.");
        }
    }
}
