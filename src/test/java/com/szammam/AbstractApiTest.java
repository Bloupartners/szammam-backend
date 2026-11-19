package com.szammam;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.szammam.identity.service.OtpSender;

/**
 * Full application (web + services + szammam-db schema on PostgreSQL in Testcontainers) driven over HTTP with MockMvc.
 * All API tests share this configuration, so they share one Spring context and one database container.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class AbstractApiTest {

    @Autowired
    protected MockMvc mvc;

    /** Replaces the logging SMS sender so tests can capture the generated code. */
    @MockitoBean
    protected OtpSender otpSender;

    protected static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
        return builder.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    protected static String read(ResultActions result, String path) throws Exception {
        Object value = JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
        return value == null ? null : value.toString();
    }

    /** Creates a user over the API and returns its id. */
    protected String createUser(String phone) throws Exception {
        ResultActions result = mvc.perform(json(post("/api/v1/users"), """
                {"fullName": "Test User", "phoneNumber": "%s"}""".formatted(phone)))
                .andExpect(status().isCreated());
        return read(result, "$.id");
    }
}
