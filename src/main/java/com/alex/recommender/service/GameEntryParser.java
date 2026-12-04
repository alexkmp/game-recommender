package com.alex.recommender.service;

import org.springframework.ai.document.Document;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GameEntryParser {

    private static final Pattern ENTRY_PATTERN = Pattern.compile(
            "^(?<title>.+?)\\s*-\\s*genres:\\s*(?<genres>.+?)\\s*-\\s*age:\\s*(?<year>\\d{4})\\s*-\\s*rating:\\s*(?<rating>\\d+)\\s*-\\s*steamdeck rating:\\s*(?<steamdeck>\\d+)\\s*\\((?<level>[^)]+)\\)$");

    private GameEntryParser() {
    }

    public static Optional<Document> toDocument(String line, String filename) {
        String trimmed = line.trim();
        Matcher matcher = ENTRY_PATTERN.matcher(trimmed);
        if (!matcher.matches()) {
            return Optional.empty();
        }

        Map<String, Object> metadata = new HashMap<>();
        metadata.put("title", matcher.group("title").trim());
        metadata.put("genres", matcher.group("genres").trim());
        metadata.put("year", Integer.parseInt(matcher.group("year")));
        metadata.put("rating", Integer.parseInt(matcher.group("rating")));
        metadata.put("steamdeck", Integer.parseInt(matcher.group("steamdeck")));
        metadata.put("steamdeck_level", matcher.group("level").trim());
        metadata.put("source", filename);

        String md5Hex = DigestUtils.md5DigestAsHex(
                (filename + "|" + trimmed).getBytes(StandardCharsets.UTF_8));
        String id = md5Hex.replaceFirst(
                "^(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})$", "$1-$2-$3-$4-$5");

        return Optional.of(Document.builder().id(id).text(trimmed).metadata(metadata).build());
    }
}
