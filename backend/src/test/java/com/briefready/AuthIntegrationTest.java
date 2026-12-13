package com.briefready;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void registerLoginMeAndLogoutFlow() throws Exception {
        String email = uniqueEmail();
        String token = register(email, "Ada Lovelace");

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.displayName").value("Ada Lovelace"));

        mockMvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "Password123!"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value(email));
    }

    @Test
    void duplicateEmailIsRejectedWithConflict() throws Exception {
        String email = uniqueEmail();
        register(email, "First User");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"displayName": "Second User", "email": "%s", "password": "Password123!"}
                                """.formatted(email.toUpperCase())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void wrongPasswordIsRejectedWithoutLeakingDetails() throws Exception {
        String email = uniqueEmail();
        register(email, "Grace Hopper");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email": "%s", "password": "WrongPassword!"}
                                """.formatted(email)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Incorrect email or password."));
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

    private String register(String email, String displayName) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"displayName": "%s", "email": "%s", "password": "Password123!"}
                                """.formatted(displayName, email)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    private String uniqueEmail() {
        return "auth-" + UUID.randomUUID() + "@example.com";
    }
}
