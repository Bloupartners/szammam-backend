package com.szammam.identity.web;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.szammam.AbstractApiTest;
import com.szammam.TestData;

class DeviceApiTest extends AbstractApiTest {

    @Test
    void registersListsUpdatesAndDeletesDevices() throws Exception {
        String userId = createUser(TestData.phone());
        String token = "push-" + UUID.randomUUID();

        var created = mvc.perform(json(post("/api/v1/users/{id}/devices", userId), """
                {"platform": "ANDROID", "pushToken": "%s", "appVersion": "1.2.0"}""".formatted(token)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId").value(userId))
                .andExpect(jsonPath("$.platform").value("ANDROID"))
                .andExpect(jsonPath("$.pushToken").value(token))
                .andExpect(jsonPath("$.lastSeenAt").isNotEmpty());
        String deviceId = read(created, "$.id");

        mvc.perform(get("/api/v1/users/{id}/devices", userId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(deviceId));

        mvc.perform(json(patch("/api/v1/devices/{id}", deviceId), """
                {"appVersion": "1.3.0"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.appVersion").value("1.3.0"))
                .andExpect(jsonPath("$.pushToken").value(token));

        mvc.perform(delete("/api/v1/devices/{id}", deviceId)).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/devices/{id}", deviceId)).andExpect(status().isNotFound());
    }

    @Test
    void reRegisteringKnownPushTokenMovesDeviceToNewUser() throws Exception {
        String firstUser = createUser(TestData.phone());
        String secondUser = createUser(TestData.phone());
        String token = "push-" + UUID.randomUUID();
        String body = """
                {"platform": "IOS", "pushToken": "%s"}""".formatted(token);

        String deviceId = read(mvc.perform(json(post("/api/v1/users/{id}/devices", firstUser), body))
                .andExpect(status().isCreated()), "$.id");

        mvc.perform(json(post("/api/v1/users/{id}/devices", secondUser), body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(deviceId))
                .andExpect(jsonPath("$.userId").value(secondUser));

        mvc.perform(get("/api/v1/users/{id}/devices", firstUser)).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void updatingToAnotherDevicesPushTokenConflicts() throws Exception {
        String userId = createUser(TestData.phone());
        String takenToken = "push-" + UUID.randomUUID();
        mvc.perform(json(post("/api/v1/users/{id}/devices", userId), """
                {"platform": "ANDROID", "pushToken": "%s"}""".formatted(takenToken))).andExpect(status().isCreated());
        String otherId = read(mvc.perform(json(post("/api/v1/users/{id}/devices", userId), """
                {"platform": "WEB"}""")).andExpect(status().isCreated()), "$.id");

        mvc.perform(json(patch("/api/v1/devices/{id}", otherId), """
                {"pushToken": "%s"}""".formatted(takenToken)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("push_token_taken"));
    }

    @Test
    void rejectsMissingPlatformAndUnknownUser() throws Exception {
        String userId = createUser(TestData.phone());
        mvc.perform(json(post("/api/v1/users/{id}/devices", userId), "{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.platform").exists());

        mvc.perform(json(post("/api/v1/users/{id}/devices", UUID.randomUUID()), """
                {"platform": "WEB"}"""))
                .andExpect(status().isNotFound());
    }
}
