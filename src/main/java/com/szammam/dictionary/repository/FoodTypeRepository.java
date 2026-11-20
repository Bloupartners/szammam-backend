package com.szammam.dictionary.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.szammam.dictionary.domain.FoodType;

public interface FoodTypeRepository extends JpaRepository<FoodType, Short> {

    List<FoodType> findAllByOrderBySortOrderAscCodeAsc();

    List<FoodType> findAllByActiveTrueOrderBySortOrderAscCodeAsc();

    List<FoodType> findAllByActiveTrueAndCodeIn(Collection<String> codes);

    boolean existsByCode(String code);
}
