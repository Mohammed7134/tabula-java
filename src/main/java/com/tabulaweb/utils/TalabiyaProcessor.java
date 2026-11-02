package com.tabulaweb.utils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.time.temporal.TemporalAdjusters;

import com.tabulaweb.model.CatalogueItem;
import com.tabulaweb.model.Expiry;
import com.tabulaweb.model.briefItem;

public class TalabiyaProcessor {

    private static final Set<String> specialCodes = Set.of(
            "6505-99-02-06542", "6505-99-02-06543", "6505-99-02-06546",
            "6505-99-02-06547", "6505-99-02-06534", "6505-99-02-06531",
            "6505-99-02-05571", "6505-99-02-05572", "6505-99-02-05591", "6505-99-02-06545", "6505-99-02-08062", "6505-99-02-08065"
    );

    public static List<CatalogueItem> writeTalabiya(List<briefItem> briefItems, List<Expiry> expiries, List<Expiry> strategicList, boolean urgent) {
        // Load catalogue items from JSON
        // This assumes CatalogueLoader.loadCatalogueFromJson() returns a List<CatalogueItem>
        List<CatalogueItem> catalogueItems = CatalogueLoader.loadCatalogueFromJson();
        // Check if briefItems which is the items movement file is null or empty
        if (briefItems == null || briefItems.isEmpty()) {
            System.out.println("No movement data found.");
            return List.of();
        }
        // Check if catalogue items are loaded successfully
        if (catalogueItems == null || catalogueItems.isEmpty()) {
            System.out.println("No catalogue items found.");
            return List.of();
        }
        // Process each brief item and match it with catalogue items
        // and do same with the strategic list and set the expiry date for the catalogue items
        for (Expiry m : strategicList) {
            // Process strategic items matching with catalogue items and set the expiry date
            String code = m.getCode();
            String finalCode = formatCode(code);
            if (finalCode != null
                    && finalCode.matches("\\d{12,13}") // must be 12 or 13 digits
                    && finalCode.startsWith("6505")) {
                List<CatalogueItem> matchingItems;
                // Filter catalogue items based on ITEMNO
                matchingItems = catalogueItems.stream()
                        .filter(c -> {
                            if (c.getITEMNO() == null) {
                                return false; // skip null ITEMNO
                            }
                            String itemCode = c.getITEMNO();
                            return itemCode.contains(finalCode);
                        })
                        .sorted(Comparator.comparingDouble((CatalogueItem c) -> parseDoubleSafe(c.getPACK())).reversed())
                        .collect(Collectors.toList());
                if (matchingItems.isEmpty()) {
                    System.out.println("No match found for strategic item with code: " + code);
                    continue;
                }
                for (CatalogueItem item : matchingItems) {
                    // item.setEXPIRY(UpdateExpiryDate.convertDateFormat(m.getDate()));
                    item.setSTRATEGIC(m.getQuantity());
                    // item.setTOTAL("-----");
                    // item.setNOTE("[NM]");
                }
            } else {
                System.out.println("Invalid code format for strategic item: " + code);
            }
        }
        for (briefItem m : briefItems) {
            String code = m.getCode();
            String finalCode = formatCode(code);
            if (finalCode != null
                    && finalCode.matches("\\d{12,13}") // must be 12 or 13 digits
                    && finalCode.startsWith("6505")) {

                List<CatalogueItem> matchingItems;
                // Filter catalogue items based on ITEMNO
                matchingItems = catalogueItems.stream()
                        .filter(c -> {
                            if (c.getITEMNO() == null) {
                                return false; // skip null ITEMNO
                            }
                            // System.out.println("Checking item: " + c.getITEMNO() + " against code: " + finalCode);
                            String itemCode = c.getITEMNO();
                            return itemCode.contains(finalCode);
                        })
                        .sorted(Comparator.comparingDouble((CatalogueItem c) -> parseDoubleSafe(c.getPACK())).reversed())
                        .collect(Collectors.toList());
                if (matchingItems.isEmpty()) {
                    System.out.println("No match found for " + m.getName());
                    continue;
                }
                for (CatalogueItem item : matchingItems) {
                    item.setSTOCK(m.getCurrentStock());
                    item.setMOVEMENT(m.getTotalOut());
                    double packSize = parseDoubleSafe(item.getPACK());
                    if (packSize <= 0) {
                        continue;
                    }
                    item.setEXPIRY(m.getExpiry());
                    LocalDate expiryDate = parseDate(item.getEXPIRY());
                    double difference = m.getDifference();
                    // System.out.println("Processing item: " + item.getITEMNO() + ", difference: " + difference);
                    if (difference < 0) {
                        int total = 0;
                        if ((parseDoubleSafe(item.getCARTON())/packSize) % 1 == 0) {
                            int cartons = (int) Math.round(Math.abs(difference) / parseDoubleSafe(item.getCARTON()));
                            total = (int) Math.round(cartons * parseDoubleSafe(item.getCARTON())/packSize);
                        } else {
                            item.setTOTAL("-----");
                            item.setNOTE("[UF]");
                            continue;
                        }
                        if (Boolean.TRUE.equals(item.getIGNORE())) {
                            item.setTOTAL("-----");
                            item.setNOTE("[IG]");
                            continue;
                        }
                        if (m.isDone()) {
                            item.setTOTAL("-----");
                            item.setNOTE("[DN]");
                            continue;
                        }
                        if (expiryDate != null && expiryDate.isAfter(LocalDate.now().plusMonths(1).withDayOfMonth(1).plusMonths(6))) {
                            if (total >= 3) {
                                if (m.getCurrentStock()/m.getTotalOut() < 0.9) {
                                    item.setTOTAL(String.valueOf(total));
                                    System.out.println("total already set to " + total + " for item: " + item.getITEMNO());
                                    m.setDone(true);
                                } else {
                                    item.setTOTAL("-----");
                                    item.setNOTE("[NN]");
                                }
                            } else {
                                item.setTOTAL("-----");
                                item.setNOTE("[UF]");
                            }
                        } else {
                            if (urgent) {
                                item.setTOTAL("[........]");
                                item.setNOTE("[NE]");
                                m.setDone(true);
                            } else {
                                if (total >= 3) {
                                        if (m.getCurrentStock()/(m.getTotalOut()/3) < 0.9) {
                                            LocalDate today = LocalDate.now();
                                            LocalDate endOfMonth = today.with(TemporalAdjusters.lastDayOfMonth());
                                            LocalDate endOfTwoMonths = today.plusMonths(2).with(TemporalAdjusters.lastDayOfMonth());

                                            if (expiryDate != null && expiryDate.isBefore(endOfTwoMonths) && expiryDate.isAfter(endOfMonth)) {
                                                item.setTOTAL("[........]");
                                                item.setNOTE("[NE]");
                                                m.setDone(true);
                                            } else {
                                                item.setTOTAL(String.valueOf((int) Math.round(((m.getTotalOut()/3) - m.getCurrentStock())/packSize)));
                                                System.out.println("total already set to " + total + " for item: " + item.getITEMNO());
                                                item.setNOTE("[NE]");
                                                m.setDone(true);
                                            }
                                        } else {
                                            item.setTOTAL("-----");
                                            item.setNOTE("[NN]");
                                        }
                                    
                                } else {
                                    item.setTOTAL("-----");
                                    item.setNOTE("[UF]");
                                }
                            }
                        }
                    } else {
                        item.setTOTAL("-----");
                        item.setNOTE("[NN]");
                    }
                }
            } else {
                System.out.println("Invalid code format: " + code + " for item: " + m.getName());
            }
        }
        //loop through the catalogue items and if the total is zero search its code in expirieslist set the expiry date
        for (CatalogueItem item : catalogueItems) {
            if (item.getTOTAL() == null) {
                String code = item.getITEMNO();
                if (code != null && !code.isEmpty()) {
                    Expiry expiry = expiries.stream()
                            .filter(e -> {
                                String finalCode = formatCode(e.getCode());
                                return code.contains(finalCode);
                            })
                            .findFirst()
                            .orElse(null);
                    if (expiry != null) {
                        item.setSTOCK(expiry.getQuantity());
                        item.setEXPIRY(UpdateExpiryDate.convertDateFormat(expiry.getDate()));
                        item.setTOTAL("-----");
                        item.setNOTE("[NM]");
                    } else {
                        if (!item.getIGNORE()) {
                            item.setSTOCK(0);
                            System.out.println("No expiry found for code: " + code);
                            item.setTOTAL("[........]");
                            item.setNOTE("[N/A]");
                        } else {
                            item.setTOTAL("-----");
                            item.setNOTE("[IG]");
                        }

                    }
                } else {
                    System.out.println("Invalid ITEMNO for item: " + item.getITEMDESC());
                }
            }
        }
        if (urgent) {
            return filterItems(catalogueItems);
        }
        
        CatalogueSorter.sortCatalogue(catalogueItems);
        return catalogueItems;
    }
    private static List<CatalogueItem> filterItems(List<CatalogueItem> items) {
        List<CatalogueItem> filteredCatalogue = items.stream()
            .filter(item -> {
                double stock = item.getSTOCK();
                double movement = item.getMOVEMENT();
                double minimum = parseDoubleSafe(item.getMINIMUM());
                boolean nm = item.getNOTE() != null && item.getNOTE().contains("[NM]");
                return (stock < minimum) && !nm && !item.getIGNORE();
            })
            .collect(Collectors.toList());
            filteredCatalogue = filteredCatalogue.stream()
                .collect(Collectors.groupingBy(item -> item.getITEMNO().substring(0, 12)))
                .values().stream()
                .flatMap(group -> {
                    // 1️⃣ Collect special items (always keep them)
                    List<CatalogueItem> specials = group.stream()
                        .filter(item -> specialCodes.contains(item.getITEMNO()))
                        .collect(Collectors.toList());

                    // 2️⃣ Collect non-specials
                    List<CatalogueItem> nonSpecials = group.stream()
                        .filter(item -> !specialCodes.contains(item.getITEMNO()))
                        .collect(Collectors.toList());

                    // Split non-specials into zero and non-zero totals
                    List<CatalogueItem> nonZeroTotals = nonSpecials.stream()
                        .filter(item -> parseDoubleSafe(item.getTOTAL()) != 0)
                        .collect(Collectors.toList());

                    List<CatalogueItem> zeroTotals = nonSpecials.stream()
                        .filter(item -> parseDoubleSafe(item.getTOTAL()) == 0)
                        .collect(Collectors.toList());

                    List<CatalogueItem> resultNonSpecials = new ArrayList<>();

                    if (!nonZeroTotals.isEmpty()) {
                        // Case 1️⃣ and 3️⃣: keep only one non-zero instance
                        resultNonSpecials.add(nonZeroTotals.get(0));
                    } else if (!zeroTotals.isEmpty()) {
                        // Case 2️⃣: all zeros → keep one zero instance
                        resultNonSpecials.add(zeroTotals.get(0));
                    }

                    // 3️⃣ Merge specials and non-specials
                    List<CatalogueItem> result = new ArrayList<>();
                    result.addAll(specials);
                    result.addAll(resultNonSpecials);

                    return result.stream();
                })
                .collect(Collectors.toList());
        return filteredCatalogue;
    }
    private static double parseDoubleSafe(String val) {
        try {
            return Double.parseDouble(val);
        } catch (NumberFormatException | NullPointerException e) {
            return 0;
        }
    }

    private static LocalDate parseDate(String dateStr) {
        try {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd/MM/yyyy");
            return LocalDate.parse(dateStr, formatter);
        } catch (Exception e) {
            return null;
        }
    }

    private static String formatCode(String code) {
        if (specialCodes.contains(code)) {
            code = code.replaceFirst("6505-99", "6505-02").replace("-", "");
            // System.out.println("ITEMNO: " + code + " is a special code, formatted to: " + code);

        } else {
            code = code.replaceFirst("6505-99", "6505-02").replace("-", "");
            if (code.length() > 12) {
                code = code.substring(0, 12);
            }
        }
        return code;
    }
    
}
