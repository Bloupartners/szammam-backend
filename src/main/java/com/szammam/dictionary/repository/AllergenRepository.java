package com.szammam.dictionary.repository;

import java.util.Collection;
import java.util.List;

import com.szammam.dictionary.domain.Allergen;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AllergenRepository extends JpaRepository<Allergen, Short> {

	List<Allergen> findAllByActiveTrueOrderBySortOrderAscCodeAsc();

	List<Allergen> findAllByActiveTrueAndCodeIn(Collection<String> codes);

}
