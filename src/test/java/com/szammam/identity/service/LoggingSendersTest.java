package com.szammam.identity.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.szammam.identity.domain.OtpPurpose;

/**
 * The logging SMS and e-mail senders write codes and confirmation links to the log and deliver nothing. They exist
 * only with {@code szammam.notifications.log-only=true} (the dev profile); anywhere else the application has no
 * sender and does not start until real ones are added.
 */
@ExtendWith(OutputCaptureExtension.class)
class LoggingSendersTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(LoggingOtpSender.class, LoggingEmailSender.class);

    @Test
    void absentByDefault() {
        context.run(app -> {
            assertThat(app).doesNotHaveBean(OtpSender.class);
            assertThat(app).doesNotHaveBean(EmailSender.class);
        });
    }

    @Test
    void absentWhenSwitchedOff() {
        context.withPropertyValues("szammam.notifications.log-only=false").run(app -> {
            assertThat(app).doesNotHaveBean(OtpSender.class);
            assertThat(app).doesNotHaveBean(EmailSender.class);
        });
    }

    @Test
    void presentAndLoggingWhenSwitchedOn(CapturedOutput output) {
        context.withPropertyValues("szammam.notifications.log-only=true").run(app -> {
            assertThat(app).hasSingleBean(OtpSender.class).hasSingleBean(EmailSender.class);
            assertThat(output).contains("szammam.notifications.log-only");

            app.getBean(OtpSender.class).send("+48500000101", "123456", OtpPurpose.LOGIN);
            app.getBean(EmailSender.class).send(
                    new EmailSender.EmailMessage("a@example.com", "Subject", "link?token=abc"));
            assertThat(output).contains("+48500000101", "123456", "a@example.com", "link?token=abc");
        });
    }
}
