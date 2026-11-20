package com.szammam.dictionary.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.szammam.dictionary.domain.Allergen;

public interface AllergenRepository extends JpaRepository<Allergen, Short> {

    List<Allergen> findAllByActiveTrueOrderBySortOrderAscCodeAsc();

    List<Allergen> findAllByActiveTrueAndCodeIn(Collection<String> codes);
}
