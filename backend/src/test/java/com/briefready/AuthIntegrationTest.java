package com.briefready;

import com.briefready.entity.EmailOtpChallenge;
import com.briefready.repository.EmailOtpChallengeRepository;
import com.briefready.service.OtpDeliveryException;
import com.briefready.service.OtpEmailSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private EmailOtpChallengeRepository otpChallengeRepository;

    @MockitoBean
    private OtpEmailSender otpEmailSender;

    private final AtomicReference<String> deliveredCode = new AtomicReference<>();

    @BeforeEach
    void captureEmailOtp() {
        reset(otpEmailSender);
        doAnswer(invocation -> {
            deliveredCode.set(invocation.getArgument(1));
            return null;
        }).when(otpEmailSender).send(anyString(), anyString());
    }

    @Test
    void emailOtpCreatesAccountSignsInAndIsSingleUse() throws Exception {
        String email = uniqueEmail();
        requestOtp(email);
        String code = deliveredCode.get();
        assertThat(code).matches("\\d{6}");

        MvcResult verified = mockMvc.perform(post("/api/auth/otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "code": "%s", "displayName": "Ada Lovelace"}
                                """.formatted(email, code)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(jsonPath("$.user.displayName").value("Ada Lovelace"))
                .andReturn();
        String token = objectMapper.readTree(verified.getResponse().getContentAsString())
                .get("token").asText();

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.displayName").value("Ada Lovelace"));

        mockMvc.perform(post("/api/auth/otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "code": "%s"}
                                """.formatted(email, code)))
                .andExpect(status().isUnauthorized());

        requestOtp(email);
        mockMvc.perform(post("/api/auth/otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "code": "%s"}
                                """.formatted(email, deliveredCode.get())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.displayName").value("Ada Lovelace"));

        mockMvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void otpRequestIsRateLimited() throws Exception {
        String email = uniqueEmail();
        requestOtp(email);
        mockMvc.perform(post("/api/auth/otp/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s"}
                                """.formatted(email)))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void emailDeliveryFailureDoesNotCreateAnUsableOtpChallenge() throws Exception {
        String email = uniqueEmail();
        doThrow(new OtpDeliveryException("SMTP is unavailable"))
                .when(otpEmailSender).send(anyString(), anyString());

        mockMvc.perform(post("/api/auth/otp/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\"}".formatted(email)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value(
                        "Unable to send a verification email right now. Please try again later."));

        assertThat(otpChallengeRepository.findByEmail(email)).isEmpty();
    }

    @Test
    void failedOtpAttemptsArePersistedAndLimited() throws Exception {
        String email = uniqueEmail();
        requestOtp(email);
        String validCode = deliveredCode.get();
        String wrongCode = validCode.charAt(0) == '0'
                ? "1" + validCode.substring(1)
                : "0" + validCode.substring(1);

        for (int attempt = 0; attempt < 5; attempt++) {
            mockMvc.perform(post("/api/auth/otp/verify")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email": "%s", "code": "%s"}
                                    """.formatted(email, wrongCode)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value(
                            "The verification code is invalid or expired. Request a new code and try again."));
        }

        mockMvc.perform(post("/api/auth/otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "code": "%s", "displayName": "Grace Hopper"}
                                """.formatted(email, validCode)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value(
                        "The verification code is invalid or expired. Request a new code and try again."));
    }

    @Test
    void expiredOtpCannotAuthenticate() throws Exception {
        String email = uniqueEmail();
        requestOtp(email);
        EmailOtpChallenge challenge = otpChallengeRepository.findByEmail(email).orElseThrow();
        challenge.setExpiresAt(Instant.now().minusSeconds(1));
        otpChallengeRepository.save(challenge);

        mockMvc.perform(post("/api/auth/otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "code": "%s", "displayName": "Katherine Johnson"}
                                """.formatted(email, deliveredCode.get())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedProjectEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/projects"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originalRequest\":\"Build a modern website quickly\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/projects/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void previewAnalysisRemainsPublic() throws Exception {
        mockMvc.perform(post("/api/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"originalRequest\":\"Build a modern website quickly\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId").doesNotExist());
    }

    @Test
    void usersCannotSeeOrOpenEachOthersProjects() throws Exception {
        String tokenA = register(uniqueEmail(), "Owner A");
        String tokenB = register(uniqueEmail(), "Owner B");

        MvcResult created = mockMvc.perform(post("/api/projects")
                        .header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"projectName\":\"Private project\",\"originalRequest\":\"Build a modern website quickly\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long projectId = objectMapper.readTree(created.getResponse().getContentAsString())
                .get("projectId").asLong();

        mockMvc.perform(get("/api/projects/{id}", projectId).header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isNotFound());

        MvcResult listB = mockMvc.perform(get("/api/projects").header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode bodyB = objectMapper.readTree(listB.getResponse().getContentAsString());
        assertThat(bodyB.get("totalElements").asLong()).isZero();

        MvcResult listA = mockMvc.perform(get("/api/projects").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode bodyA = objectMapper.readTree(listA.getResponse().getContentAsString());
        assertThat(bodyA.get("totalElements").asLong()).isEqualTo(1);
        assertThat(bodyA.get("content").get(0).get("id").asLong()).isEqualTo(projectId);
    }

    private void requestOtp(String email) throws Exception {
        mockMvc.perform(post("/api/auth/otp/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\"}".formatted(email)))
                .andExpect(status().isAccepted());
    }

    private String register(String email, String displayName) throws Exception {
        requestOtp(email);
        MvcResult verified = mockMvc.perform(post("/api/auth/otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "code": "%s", "displayName": "%s"}
                                """.formatted(email, deliveredCode.get(), displayName)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(verified.getResponse().getContentAsString()).get("token").asText();
    }

    private String uniqueEmail() {
        return "auth-" + UUID.randomUUID() + "@example.com";
    }
}
