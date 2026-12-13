package com.briefready.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

import tools.jackson.databind.ObjectMapper;

/** Sends OTP emails over HTTPS (Resend), for hosts that block outbound SMTP ports. */
@Component
@ConditionalOnExpression("!'${app.mail.resend-api-key:}'.isEmpty()")
public class ResendOtpEmailSender implements OtpEmailSender {

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper mapper = new ObjectMapper();
    private final String apiKey;
    private final String fromAddress;

    public ResendOtpEmailSender(
            @Value("${app.mail.resend-api-key:}") String apiKey,
            @Value("${app.mail.from:}") String fromAddress
    ) {
        this.apiKey = apiKey;
        this.fromAddress = fromAddress;
    }

    @Override
    public void send(String recipient, String code) {
        if (fromAddress.isBlank()) {
            throw new OtpDeliveryException("Email delivery is not configured. Set MAIL_FROM.");
        }
        try {
            String body = mapper.writeValueAsString(Map.of(
                    "from", fromAddress,
                    "to", new String[] {recipient},
                    "subject", "Your BriefReady sign-in code",
                    "text", "Your BriefReady verification code is: " + code
                            + "\n\nThis code expires shortly and can only be used once. "
                            + "If you did not request it, you can ignore this email.\n"));
            HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.resend.com/emails"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new OtpDeliveryException("Resend rejected the email: HTTP " + response.statusCode() + " " + response.body());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OtpDeliveryException("The verification email could not be sent.", e);
        } catch (java.io.IOException e) {
            throw new OtpDeliveryException("The verification email could not be sent.", e);
        }
    }
}
