package com.learnflow.backend.ai;

import com.learnflow.backend.catalog.CatalogService.ProductName;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

final class AdvisorProductMatch {

    private static final Pattern CHOICE = Pattern.compile(
        "^(?:(?:toi |minh |em )?(?:chon |lay ))?(?:(?:mau|san pham|so) )?(?:thu |so )?([1-8])$");

    private AdvisorProductMatch() {}

    static List<Long> exact(String message, List<ProductName> products) {
        String query = " " + AdvisorText.words(message) + " ";
        var matches = products.stream()
            .filter(p -> query.contains(" " + AdvisorText.words(p.name()) + " "))
            .toList();
        // Drop a shorter name only when it forms part of another matched catalog name.
        return matches.stream().filter(p -> {
            String name = AdvisorText.words(p.name());
            return matches.stream().map(other -> AdvisorText.words(other.name()))
                .noneMatch(other -> !other.equals(name) && (" " + other + " ").contains(" " + name + " "));
        }).map(ProductName::id).limit(8).toList();
    }

    static List<Long> byQuery(String rawQuery, List<ProductName> products) {
        String query = AdvisorText.productQuery(rawQuery);
        if (query.isBlank()) return List.of();
        String[] terms = query.split(" ");
        var sameWords = products.stream()
            .filter(p -> Arrays.equals(sortedWords(p.name()), sortedWords(query)))
            .map(ProductName::id).limit(8).toList();
        if (!sameWords.isEmpty()) return sameWords;
        return products.stream()
            .filter(p -> {
                String name = " " + AdvisorText.words(p.name()) + " ";
                return Arrays.stream(terms).allMatch(term -> name.contains(" " + term + " "));
            })
            .map(ProductName::id).limit(8).toList();
    }

    static Long choice(String message, List<Long> choices) {
        var match = CHOICE.matcher(AdvisorText.words(message));
        if (!match.matches()) return null;
        int index = Integer.parseInt(match.group(1)) - 1;
        return index < choices.size() ? choices.get(index) : null;
    }

    private static String[] sortedWords(String text) {
        return Arrays.stream(AdvisorText.words(text).split(" ")).sorted().toArray(String[]::new);
    }
}
