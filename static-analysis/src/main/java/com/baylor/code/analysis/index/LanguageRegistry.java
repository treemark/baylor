package com.baylor.code.analysis.index;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

/**
 * Single source of truth for which source-file extensions are indexable and their language
 * label. Localizes language knowledge so the indexer stays language-agnostic: adding a
 * language later is a one-line map entry here (plus a dedicated AST parser, separately).
 */
@Component
public class LanguageRegistry {

    private static final Map<String, String> EXTENSION_TO_LANGUAGE = Map.of(
            "java", "java"
            // future: "kt" -> "kotlin", "py" -> "python", "js" -> "javascript", ...
    );

    public boolean isIndexable(String extension) {
        return extension != null && EXTENSION_TO_LANGUAGE.containsKey(extension.toLowerCase());
    }

    public String languageFor(String extension) {
        return EXTENSION_TO_LANGUAGE.getOrDefault(extension.toLowerCase(), extension.toLowerCase());
    }

    public Set<String> indexableExtensions() {
        return EXTENSION_TO_LANGUAGE.keySet();
    }
}
