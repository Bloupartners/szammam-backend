package com.szammam.identity.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code szammam.login.*}: partners-panel password login is refused for an account after
 * {@code maxFailures} wrong passwords within {@code lockWindow} (counted since its last
 * successful login).
 */
@ConfigurationProperties("szammam.login")
public record LoginProperties(@DefaultValue("5") int maxFailures, @DefaultValue("15m") Duration lockWindow) {
}
