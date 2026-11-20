package com.szammam.common.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * PostgreSQL advisory locks held until the current transaction ends. Used to serialise checks that count rows
 * (codes per phone, failed logins per account), so parallel requests cannot all pass the same check.
 */
@Component
public class TransactionLocks {

    private final JdbcTemplate jdbc;

    public TransactionLocks(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Blocks until no other transaction holds a lock with this key; released at commit or rollback. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(String key) {
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))::text", String.class, key);
    }
}
