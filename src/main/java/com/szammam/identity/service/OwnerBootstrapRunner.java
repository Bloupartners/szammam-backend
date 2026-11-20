package com.szammam.identity.service;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import com.szammam.identity.config.OwnerProperties;

import lombok.RequiredArgsConstructor;

/**
 * Runs {@link OwnerBootstrap} at startup. A separate bean on purpose: the call goes through the Spring proxy, so
 * {@code bootstrap} runs in its transaction (a call from inside {@code OwnerBootstrap} itself would not).
 */
@Component
@RequiredArgsConstructor
public class OwnerBootstrapRunner implements ApplicationRunner {

    private final OwnerProperties properties;
    private final OwnerBootstrap ownerBootstrap;

    @Override
    public void run(ApplicationArguments args) {
        ownerBootstrap.bootstrap(properties);
    }
}
