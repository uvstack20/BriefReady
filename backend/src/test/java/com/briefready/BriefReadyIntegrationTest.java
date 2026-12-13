package com.briefready;

import com.briefready.service.OtpEmailSender;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class BriefReadyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private OtpEmailSender otpEmailSender;

    @Test
    void fullEndToEndLifecycle_persistsAndTransitionsCleanly() throws Exception {
        String token = registerAndGetToken("lifecycle@example.com");
        String auth = "Bearer " + token;

        // 1. Create & analyze project
        MvcResult createRes = mockMvc.perform(post("/api/projects")
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "projectName": "Studio Portfolio",
                                  "originalRequest": "Build a modern 4 pages website with a contact form quickly."
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.brief.version").value(1))
                .andReturn();

        JsonNode created = objectMapper.readTree(createRes.getResponse().getContentAsString());
        long projectId = created.get("projectId").asLong();
        long deliverableId = created.get("deliverables").get(0).get("id").asLong();
        long questionId = created.get("questions").get(0).get("id").asLong();

        // 2. Get project
        mockMvc.perform(get("/api/projects/{id}", projectId).header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectName").value("Studio Portfolio"))
                .andExpect(jsonPath("$.brief.version").value(1));

        // 3. Edit brief -> version 2
        mockMvc.perform(put("/api/projects/{id}/brief", projectId)
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "content": "# Project Brief: Studio Portfolio\\n\\n## Timeline\\n15 March 2027",
                                  "fields": [
                                    { "key": "timeline", "label": "Timeline", "value": "15 March 2027", "status": "CONFIRMED" }
                                  ]
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.editedByUser").value(true));

        // 4. Toggle deliverable & add manual deliverable
        mockMvc.perform(patch("/api/projects/{id}/deliverables/{deliverableId}", projectId, deliverableId)
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"complete\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.complete").value(true));

        mockMvc.perform(post("/api/projects/{id}/deliverables", projectId)
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"Deploy to Netlify\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.source").value("USER"));

        // 5. Answer question
        mockMvc.perform(patch("/api/projects/{id}/questions/{questionId}", projectId, questionId)
                        .header("Authorization", auth)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"answer\":\"15 March 2027\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.answer").value("15 March 2027"));

        // 6. Reanalyze keeps v1 and v2 and creates v3
        mockMvc.perform(post("/api/projects/{id}/reanalyze", projectId).header("Authorization", auth))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.brief.version").value(3));

        MvcResult historyRes = mockMvc.perform(get("/api/projects/{id}/briefs", projectId).header("Authorization", auth))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode history = objectMapper.readTree(historyRes.getResponse().getContentAsString());
        assertThat(history).hasSize(3);

        // 7. Export markdown & text
        MvcResult exportRes = mockMvc.perform(get("/api/projects/{id}/export?format=text", projectId)
                        .header("Authorization", auth))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(exportRes.getResponse().getContentAsString())
                .contains("PROJECT BRIEF: Studio Portfolio")
                .contains("Deploy to Netlify");

        // 8. Delete & confirm 404
        mockMvc.perform(delete("/api/projects/{id}", projectId).header("Authorization", auth))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/projects/{id}", projectId).header("Authorization", auth))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private String registerAndGetToken(String email) throws Exception {
        java.util.concurrent.atomic.AtomicReference<String> deliveredCode = new java.util.concurrent.atomic.AtomicReference<>();
        doAnswer(invocation -> {
            deliveredCode.set(invocation.getArgument(1));
            return null;
        }).when(otpEmailSender).send(anyString(), anyString());

        mockMvc.perform(post("/api/auth/otp/request")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"displayName": "Test User", "email": "%s"}
                                """.formatted(email)))
                .andExpect(status().isAccepted());
        MvcResult result = mockMvc.perform(post("/api/auth/otp/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"displayName": "Test User", "email": "%s", "code": "%s"}
                                """.formatted(email, deliveredCode.get())))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }
}
