package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.service.caseanalysis.projection.ProjectionAssertionFieldContract;
import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Recursively reads user-facing result text while excluding identity and provenance metadata. */
final class StructuredTextWalker {
    private StructuredTextWalker() {}

    static String text(Object value) {
        return String.join(" ", strings(value));
    }

    static List<String> strings(Object value) {
        List<String> out = new ArrayList<>();
        collect(value, out, new IdentityHashMap<>());
        return List.copyOf(out);
    }

    static String assertionText(String projection, Object row) {
        return String.join(" ", assertionStrings(projection, row));
    }

    static List<String> assertionStrings(String projection, Object row) {
        if (!(row instanceof Map<?, ?> map)) return List.of();
        List<String> out = new ArrayList<>();
        IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
        map.forEach((key, value) -> {
            if (ProjectionAssertionFieldContract.role(projection, key)
                    == ProjectionAssertionFieldContract.FieldRole.ASSERTION) {
                collectAssertion(value, out, seen);
            }
        });
        return List.copyOf(out);
    }

    static boolean metadataKey(Object key) {
        return key != null && ProjectionAssertionFieldContract.role("", key)
                == ProjectionAssertionFieldContract.FieldRole.METADATA;
    }

    private static void collectAssertion(
            Object value, List<String> out, IdentityHashMap<Object, Boolean> seen) {
        if (value instanceof Map<?, ?> map) {
            if (seen.put(value, Boolean.TRUE) != null) return;
            map.forEach((key, nested) -> {
                if (!ProjectionAssertionFieldContract.excludedNestedField(key)) {
                    collectAssertion(nested, out, seen);
                }
            });
            return;
        }
        if (value instanceof Collection<?> collection) {
            if (seen.put(value, Boolean.TRUE) != null) return;
            collection.forEach(nested -> collectAssertion(nested, out, seen));
            return;
        }
        if (value != null && value.getClass().isArray()) {
            if (seen.put(value, Boolean.TRUE) != null) return;
            for (int i = 0; i < Array.getLength(value); i++) {
                collectAssertion(Array.get(value, i), out, seen);
            }
            return;
        }
        collect(value, out, seen);
    }

    private static void collect(Object value, List<String> out, IdentityHashMap<Object, Boolean> seen) {
        if (value == null) return;
        if (value instanceof CharSequence text) {
            String normalized = text.toString().trim();
            if (!normalized.isEmpty()) out.add(normalized);
            return;
        }
        if (value instanceof Map<?, ?> map) {
            if (seen.put(value, Boolean.TRUE) != null) return;
            map.forEach((key, nested) -> {
                if (!metadataKey(key)) collect(nested, out, seen);
            });
            return;
        }
        if (value instanceof Collection<?> collection) {
            if (seen.put(value, Boolean.TRUE) != null) return;
            collection.forEach(nested -> collect(nested, out, seen));
            return;
        }
        if (value.getClass().isArray()) {
            if (seen.put(value, Boolean.TRUE) != null) return;
            for (int i = 0; i < Array.getLength(value); i++) {
                collect(Array.get(value, i), out, seen);
            }
        }
    }
}
