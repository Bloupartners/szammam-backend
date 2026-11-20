package com.szammam.dictionary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** The 14 allergens of EU Regulation 1169/2011 (V8 reference data). Read-only here; looked up by code. */
@Entity
@Table(name = "allergens")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Allergen {

    @Id
    private Short id;

    @Column(nullable = false, unique = true, length = 30)
    private String code;

    @Column(name = "name_en", nullable = false, length = 60)
    private String nameEn;

    @Column(name = "name_pl", nullable = false, length = 60)
    private String namePl;

    @Column(name = "icon_key", length = 60)
    private String iconKey;

    @Column(name = "sort_order", nullable = false)
    private short sortOrder;

    @Column(name = "is_active", nullable = false)
    private boolean active;
}
