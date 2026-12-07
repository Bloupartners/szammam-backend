package com.szammam.api;

import com.szammam.AbstractApiTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Unexpected exceptions become a generic 500 problem and are logged. */
@ExtendWith(OutputCaptureExtension.class)
class UnexpectedErrorApiTest extends AbstractApiTest {

	@Test
	void anUnexpectedExceptionIsA500WithoutDetailsAndIsLogged(CapturedOutput output) throws Exception {
		doThrow(new IllegalStateException("secret-internal-detail")).when(otpSender).send(any(), any(), any());

		mvc.perform(json(post(MOBILE + "/auth/otp/request"), """
				{"phoneNumber": "+48500000977"}"""))
			.andExpect(status().isInternalServerError())
			.andExpect(jsonPath("$.code").value("internal_error"))
			.andExpect(jsonPath("$.detail").value("An unexpected error occurred"))
			.andExpect(content().string(not(containsString("secret-internal-detail"))))
			.andExpect(content().string(not(containsString("IllegalStateException"))));

		assertThat(output).contains("ERROR").contains("secret-internal-detail");
	}

}
