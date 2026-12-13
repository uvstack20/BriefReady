package com.briefready.service;

public interface OtpEmailSender {
    void send(String recipient, String code);
}
