
package com.example.payment_service.service;

import com.braintreegateway.BraintreeGateway;
import com.braintreegateway.ClientTokenRequest;
import com.braintreegateway.exceptions.BraintreeException;
import com.example.payment_service.exception.BraintreeClientTokenException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class BraintreeClientTokenService {

    private final BraintreeGateway braintreeGateway;
    private final String merchantAccountId;

    public BraintreeClientTokenService(
            ObjectProvider<BraintreeGateway> braintreeGatewayProvider,
            @Value("${braintree.merchant-account-id:}") String merchantAccountId) {

        this.braintreeGateway = braintreeGatewayProvider.getIfAvailable();
        this.merchantAccountId = merchantAccountId;
    }

    public String generateClientToken() {

        if (braintreeGateway == null) {
            throw new BraintreeClientTokenException(
                    "Braintree Gateway is not configured."
            );
        }

        ClientTokenRequest request = new ClientTokenRequest();

        if (StringUtils.hasText(merchantAccountId)) {
            request.merchantAccountId(merchantAccountId);
        }

        try {
            return braintreeGateway.clientToken().generate(request);

        } catch (BraintreeException ex) {
            throw new BraintreeClientTokenException(
                    "Failed to generate Braintree client token.",
                    ex
            );
        }
    }
}
