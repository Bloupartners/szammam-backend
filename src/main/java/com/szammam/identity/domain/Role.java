package com.szammam.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Role dictionary with fixed ids (1 ADMIN, 2 VENDOR, 3 COURIER, 4 CUSTOMER, 5 OWNER), seeded by szammam-db. Read-only here. */
@Entity
@Table(name = "roles")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Role {

    public static final String ADMIN = "ADMIN";
    public static final String VENDOR = "VENDOR";
    public static final String COURIER = "COURIER";
    public static final String CUSTOMER = "CUSTOMER";
    public static final String OWNER = "OWNER";

    @Id
    private Short id;

    @Column(nullable = false, unique = true, length = 30)
    private String code;

    @Column(nullable = false, length = 60)
    private String name;

    public Role(String code, String name) {
        this.code = code;
        this.name = name;
    }
}
