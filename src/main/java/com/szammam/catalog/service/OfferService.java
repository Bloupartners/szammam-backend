package com.szammam.catalog.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.catalog.domain.Offer;
import com.szammam.catalog.domain.OfferStatus;
import com.szammam.catalog.repository.MenuItemRepository;
import com.szammam.catalog.repository.OfferRepository;
import com.szammam.common.web.ApiException;

import lombok.RequiredArgsConstructor;

/**
 * Offers (docs/access-matrix.md, "Menu, stock and offers"): a DRAFT is fully editable; once ACTIVE the item, price
 * and start are fixed (customers saw them); SOLD_OUT, EXPIRED and CANCELLED offers are read-only. Statuses are
 * judged as customers see them now ({@link Offer#effectiveStatus}).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class OfferService {

    public static final String ENTITY = "offers";

    private final OfferRepository offerRepository;
    private final MenuItemRepository itemRepository;
    private final AuditService auditService;
    private final Clock clock;

    /** null = unchanged; an empty description removes it; quantityLimit 0 removes the limit. */
    public record OfferChanges(UUID menuItemId, String title, String description, BigDecimal offerPrice,
            Integer quantityLimit, Instant startsAt, Instant endsAt) {
    }

    public Instant now() {
        return clock.instant();
    }

    @Transactional(readOnly = true)
    public List<Offer> list(UUID vendorId, OfferStatus status) {
        Instant now = clock.instant();
        return offerRepository.findAllByVendorIdOrderByStartsAtDescIdAsc(vendorId).stream()
                .filter(offer -> status == null || offer.effectiveStatus(now) == status)
                .toList();
    }

    @Transactional(readOnly = true)
    public Offer get(UUID vendorId, UUID id) {
        return offerRepository.findByIdAndVendorId(id, vendorId).orElseThrow(() -> ApiException.notFound("Offer", id));
    }

    public Offer create(UUID actorId, UUID vendorId, OfferChanges values) {
        requireOwnLiveItem(vendorId, values.menuItemId());
        Offer offer = new Offer(vendorId);
        offer.setMenuItemId(values.menuItemId());
        offer.setTitle(values.title().trim());
        offer.setOfferPrice(values.offerPrice().setScale(2, RoundingMode.UNNECESSARY));
        offer.setStartsAt(values.startsAt());
        offer.setEndsAt(values.endsAt());
        applyOptional(offer, values);
        requirePeriod(offer);
        offerRepository.saveAndFlush(offer);
        auditService.record(actorId, "create", ENTITY, offer.getId(), null, snapshot(offer));
        return offer;
    }

    public Offer update(UUID actorId, UUID vendorId, UUID id, OfferChanges changes) {
        Offer offer = get(vendorId, id);
        Instant now = clock.instant();
        OfferStatus status = offer.effectiveStatus(now);
        if (status.isClosed()) {
            throw closed();
        }
        boolean draftOnly = changes.menuItemId() != null || changes.offerPrice() != null || changes.startsAt() != null;
        if (draftOnly && status != OfferStatus.DRAFT) {
            throw ApiException.conflict("offer_locked", "Once published, the item, price and start stay as they are");
        }
        if (changes.menuItemId() != null) {
            requireOwnLiveItem(vendorId, changes.menuItemId());
        }
        Map<String, Object> before = snapshot(offer);
        if (changes.menuItemId() != null) {
            offer.setMenuItemId(changes.menuItemId());
        }
        if (changes.offerPrice() != null) {
            offer.setOfferPrice(changes.offerPrice().setScale(2, RoundingMode.UNNECESSARY));
        }
        if (changes.startsAt() != null) {
            offer.setStartsAt(changes.startsAt());
        }
        if (changes.title() != null) {
            offer.setTitle(changes.title().trim());
        }
        if (changes.endsAt() != null) {
            offer.setEndsAt(changes.endsAt());
        }
        applyOptional(offer, changes);
        requirePeriod(offer);
        if (status == OfferStatus.ACTIVE && !offer.getEndsAt().isAfter(now)) {
            throw ApiException.badRequest("invalid_period", "An active offer's end must stay in the future");
        }
        offerRepository.flush();
        auditService.record(actorId, "update", ENTITY, offer.getId(), before, snapshot(offer));
        return offer;
    }

    /** DRAFT → ACTIVE (only before it ends), DRAFT / ACTIVE → CANCELLED. */
    public Offer changeStatus(UUID actorId, UUID vendorId, UUID id, OfferStatus target) {
        Offer offer = get(vendorId, id);
        Instant now = clock.instant();
        OfferStatus from = offer.effectiveStatus(now);
        boolean allowed = switch (target) {
            case ACTIVE -> from == OfferStatus.DRAFT && offer.getEndsAt().isAfter(now);
            case CANCELLED -> from == OfferStatus.DRAFT || from == OfferStatus.ACTIVE;
            default -> false;
        };
        if (!allowed) {
            throw ApiException.conflict("invalid_status_transition", "An offer cannot go from " + from + " to " + target);
        }
        offer.setStatus(target);
        offerRepository.flush();
        auditService.record(actorId, "change_status", ENTITY, offer.getId(), Map.of("status", from.dbValue()),
                Map.of("status", target.dbValue()));
        return offer;
    }

    /** Only drafts; a published offer is cancelled instead. */
    public void delete(UUID actorId, UUID vendorId, UUID id) {
        Offer offer = get(vendorId, id);
        if (offer.getStatus() != OfferStatus.DRAFT) {
            throw ApiException.conflict("offer_locked", "Only drafts can be deleted; cancel a published offer");
        }
        Map<String, Object> before = snapshot(offer);
        offerRepository.delete(offer);
        offerRepository.flush();
        auditService.record(actorId, "delete", ENTITY, id, before, null);
    }

    private void applyOptional(Offer offer, OfferChanges changes) {
        if (changes.description() != null) {
            offer.setDescription(changes.description().isBlank() ? null : changes.description().trim());
        }
        if (changes.quantityLimit() != null) {
            int limit = changes.quantityLimit();
            if (limit > 0 && limit < offer.getQuantitySold()) {
                throw ApiException.conflict("limit_below_sold", offer.getQuantitySold() + " are already sold");
            }
            offer.setQuantityLimit(limit == 0 ? null : limit);
        }
    }

    private static void requirePeriod(Offer offer) {
        if (!offer.getEndsAt().isAfter(offer.getStartsAt())) {
            throw ApiException.badRequest("invalid_period", "endsAt must be after startsAt");
        }
    }

    private void requireOwnLiveItem(UUID vendorId, UUID menuItemId) {
        itemRepository.findByIdAndVendorId(menuItemId, vendorId)
                .orElseThrow(() -> ApiException.notFound("Menu item", menuItemId));
    }

    private static ApiException closed() {
        return ApiException.conflict("offer_closed", "This offer is sold out, expired or cancelled");
    }

    private static Map<String, Object> snapshot(Offer offer) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("menuItemId", offer.getMenuItemId());
        values.put("title", offer.getTitle());
        values.put("description", offer.getDescription());
        values.put("offerPrice", offer.getOfferPrice());
        values.put("quantityLimit", offer.getQuantityLimit());
        values.put("startsAt", offer.getStartsAt().toString());
        values.put("endsAt", offer.getEndsAt().toString());
        values.put("status", offer.getStatus().dbValue());
        return values;
    }
}
