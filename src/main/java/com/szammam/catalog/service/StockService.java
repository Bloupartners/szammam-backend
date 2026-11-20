package com.szammam.catalog.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.szammam.audit.service.AuditService;
import com.szammam.catalog.domain.StockLevel;
import com.szammam.catalog.repository.MenuItemRepository;
import com.szammam.catalog.repository.StockLevelRepository;
import com.szammam.common.web.ApiException;
import com.szammam.vendor.repository.VendorLocationRepository;

import lombok.RequiredArgsConstructor;

/**
 * Daily stock per menu item, for the whole vendor or one location. Vendors set the total; orders change reserved
 * and sold, and the total never drops below them.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class StockService {

    public static final String ENTITY = "stock_levels";
    /** Stock days are local to the vendors. */
    public static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");

    private final StockLevelRepository stockRepository;
    private final MenuItemRepository itemRepository;
    private final VendorLocationRepository locationRepository;
    private final AuditService auditService;
    private final Clock clock;

    /** One day's stock (today in Warsaw when {@code date} is null), optionally for one item or location. */
    @Transactional(readOnly = true)
    public List<StockLevel> list(UUID vendorId, LocalDate date, UUID menuItemId, UUID locationId) {
        LocalDate day = date != null ? date : LocalDate.ofInstant(clock.instant(), ZONE);
        return stockRepository.findAllForVendor(vendorId, day).stream()
                .filter(stock -> menuItemId == null || menuItemId.equals(stock.getMenuItemId()))
                .filter(stock -> locationId == null || locationId.equals(stock.getLocationId()))
                .toList();
    }

    /** Creates the row for this item, location and day, or changes its total. */
    public StockLevel set(UUID actorId, UUID vendorId, UUID menuItemId, UUID locationId, LocalDate date, int total) {
        itemRepository.findByIdAndVendorId(menuItemId, vendorId)
                .orElseThrow(() -> ApiException.notFound("Menu item", menuItemId));
        if (locationId != null) {
            locationRepository.findByIdAndVendorId(locationId, vendorId)
                    .orElseThrow(() -> ApiException.notFound("Location", locationId));
        }
        StockLevel stock = stockRepository.findByMenuItemIdAndLocationIdAndDate(menuItemId, locationId, date).orElse(null);
        Map<String, Object> before = stock == null ? null : snapshot(stock);
        if (stock == null) {
            stock = new StockLevel(menuItemId, locationId, date);
        } else if (total < stock.committed()) {
            throw ApiException.conflict("stock_below_committed",
                    "Orders already hold " + stock.committed() + " of this item for that day");
        }
        stock.setQuantityTotal(total);
        stockRepository.saveAndFlush(stock);
        auditService.record(actorId, before == null ? "create" : "update", ENTITY, stock.getId(), before, snapshot(stock));
        return stock;
    }

    /** Only while nothing is reserved or sold. */
    public void delete(UUID actorId, UUID vendorId, UUID id) {
        StockLevel stock = stockRepository.findById(id)
                .filter(candidate -> itemRepository.findByIdAndVendorId(candidate.getMenuItemId(), vendorId).isPresent())
                .orElseThrow(() -> ApiException.notFound("Stock", id));
        if (stock.committed() > 0) {
            throw ApiException.conflict("stock_in_use", "Orders hold some of this stock");
        }
        Map<String, Object> before = snapshot(stock);
        stockRepository.delete(stock);
        stockRepository.flush();
        auditService.record(actorId, "delete", ENTITY, id, before, null);
    }

    private static Map<String, Object> snapshot(StockLevel stock) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("menuItemId", stock.getMenuItemId());
        values.put("locationId", stock.getLocationId());
        values.put("date", stock.getDate().toString());
        values.put("quantityTotal", stock.getQuantityTotal());
        values.put("quantityReserved", stock.getQuantityReserved());
        values.put("quantitySold", stock.getQuantitySold());
        return values;
    }
}
