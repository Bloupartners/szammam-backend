package com.szammam.dictionary.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Cuisine / food type dictionary (V8), edited by admins. Rows are referenced by vendors and menu items, so they are
 * deactivated instead of deleted, and code looks them up by {@code code}, never by id.
 */
@Entity
@Table(name = "food_types")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class FoodType {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Setter(AccessLevel.NONE)
    private Short id;

    @Column(nullable = false, unique = true, length = 30, updatable = false)
    @Setter(AccessLevel.NONE)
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
    private boolean active = true;

    public FoodType(String code, String nameEn, String namePl) {
        this.code = code;
        this.nameEn = nameEn;
        this.namePl = namePl;
    }
}
