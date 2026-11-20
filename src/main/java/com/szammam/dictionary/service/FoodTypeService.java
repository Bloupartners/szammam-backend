package com.szammam.dictionary.service;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.common.web.ApiException;
import com.szammam.dictionary.domain.FoodType;
import com.szammam.dictionary.repository.FoodTypeRepository;

import lombok.RequiredArgsConstructor;

/** The food type dictionary: ADMIN edits it, everyone else reads the active entries. Changes are audited. */
@Service
@RequiredArgsConstructor
@Transactional
public class FoodTypeService {

    public static final String ENTITY = "food_types";

    private final FoodTypeRepository foodTypeRepository;
    private final AuditService auditService;

    /** null = unchanged; an empty iconKey removes the icon. */
    public record FoodTypeChanges(String nameEn, String namePl, String iconKey, Short sortOrder, Boolean active) {
    }

    @Transactional(readOnly = true)
    public List<FoodType> list(boolean includeInactive) {
        return includeInactive
                ? foodTypeRepository.findAllByOrderBySortOrderAscCodeAsc()
                : foodTypeRepository.findAllByActiveTrueOrderBySortOrderAscCodeAsc();
    }

    public FoodType create(java.util.UUID actorId, String code, FoodTypeChanges values) {
        if (foodTypeRepository.existsByCode(code)) {
            throw ApiException.conflict("code_taken", "A food type with this code already exists");
        }
        FoodType type = new FoodType(code, values.nameEn().trim(), values.namePl().trim());
        apply(type, new FoodTypeChanges(null, null, values.iconKey(), values.sortOrder(), values.active()));
        foodTypeRepository.saveAndFlush(type);
        auditService.record(actorId, "create", ENTITY, type.getId(), null, snapshot(type));
        return type;
    }

    public FoodType update(java.util.UUID actorId, short id, FoodTypeChanges changes) {
        FoodType type = foodTypeRepository.findById(id).orElseThrow(() -> ApiException.notFound("Food type", id));
        Map<String, Object> before = snapshot(type);
        apply(type, changes);
        foodTypeRepository.flush();
        auditService.record(actorId, "update", ENTITY, type.getId(), before, snapshot(type));
        return type;
    }

    /**
     * The active food types with these codes. Unknown or inactive codes are rejected, so vendors and menus only
     * ever point at entries customers can see.
     */
    @Transactional(readOnly = true)
    public Set<FoodType> requireActive(Collection<String> codes) {
        Set<String> wanted = codes.stream().map(String::trim).collect(Collectors.toSet());
        List<FoodType> found = foodTypeRepository.findAllByActiveTrueAndCodeIn(wanted);
        if (found.size() != wanted.size()) {
            Set<String> known = found.stream().map(FoodType::getCode).collect(Collectors.toSet());
            Set<String> unknown = new HashSet<>(wanted);
            unknown.removeAll(known);
            throw ApiException.badRequest("unknown_food_type", "Unknown or inactive food type: " + String.join(", ",
                    unknown.stream().sorted().toList()));
        }
        return new HashSet<>(found);
    }

    private static void apply(FoodType type, FoodTypeChanges changes) {
        if (changes.nameEn() != null) {
            type.setNameEn(changes.nameEn().trim());
        }
        if (changes.namePl() != null) {
            type.setNamePl(changes.namePl().trim());
        }
        if (changes.iconKey() != null) {
            type.setIconKey(changes.iconKey().isBlank() ? null : changes.iconKey().trim());
        }
        if (changes.sortOrder() != null) {
            type.setSortOrder(changes.sortOrder());
        }
        if (changes.active() != null) {
            type.setActive(changes.active());
        }
    }

    private static Map<String, Object> snapshot(FoodType type) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("code", type.getCode());
        values.put("nameEn", type.getNameEn());
        values.put("namePl", type.getNamePl());
        values.put("iconKey", type.getIconKey());
        values.put("sortOrder", type.getSortOrder());
        values.put("active", type.isActive());
        return values;
    }
}
