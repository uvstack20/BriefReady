package com.briefready.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnExpression("'${app.mail.resend-api-key:}'.isEmpty()")
public class SmtpOtpEmailSender implements OtpEmailSender {

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public SmtpOtpEmailSender(
            JavaMailSender mailSender,
            @Value("${app.mail.from:}") String fromAddress
    ) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    @Override
    public void send(String recipient, String code) {
        if (fromAddress.isBlank()) {
            throw new OtpDeliveryException("Email delivery is not configured. Set MAIL_FROM.");
        }

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(recipient);
        message.setSubject("Your BriefReady sign-in code");
        message.setText("""
                Your BriefReady verification code is: %s

                This code expires shortly and can only be used once. If you did not request it, you can ignore this email.
                """.formatted(code));
        try {
            mailSender.send(message);
        } catch (MailException exception) {
            throw new OtpDeliveryException("The verification email could not be sent.", exception);
        }
    }
}
