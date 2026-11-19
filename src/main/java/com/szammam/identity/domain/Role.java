package com.szammam.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Role dictionary: ADMIN, VENDOR, COURIER, CUSTOMER. Rows, not an enum, so a new role needs no migration. */
@Entity
@Table(name = "roles")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Role {

    public static final String ADMIN = "ADMIN";
    public static final String VENDOR = "VENDOR";
    public static final String COURIER = "COURIER";
    public static final String CUSTOMER = "CUSTOMER";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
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
