package com.alex.recommender.service;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameEntryParserTest {

    private static final String LINE =
            "Baldur's Gate II: Shadows of Amn - genres: CRPG - age: 2000 - rating: 95 - steamdeck rating: 5 (platinum)";

    @Test
    void parsesValidEntryWithMetadata() {
        Optional<Document> parsed = GameEntryParser.toDocument(LINE, "2000.txt");

        assertTrue(parsed.isPresent());
        Document document = parsed.get();
        assertEquals(LINE, document.getText());

        Map<String, Object> metadata = document.getMetadata();
        assertEquals("Baldur's Gate II: Shadows of Amn", metadata.get("title"));
        assertEquals("CRPG", metadata.get("genres"));
        assertEquals(2000, metadata.get("year"));
        assertEquals(95, metadata.get("rating"));
        assertEquals(5, metadata.get("steamdeck"));
        assertEquals("platinum", metadata.get("steamdeck_level"));
        assertEquals("2000.txt", metadata.get("source"));
    }

    @Test
    void generatesDeterministicIdForSameLine() {
        String first = GameEntryParser.toDocument(LINE, "2000.txt").orElseThrow().getId();
        String second = GameEntryParser.toDocument(LINE, "2000.txt").orElseThrow().getId();
        assertEquals(first, second);
    }

    @Test
    void generatesIdInUuidFormat() {
        String id = GameEntryParser.toDocument(LINE, "2000.txt").orElseThrow().getId();
        assertDoesNotThrow(() -> UUID.fromString(id));
    }

    @Test
    void rejectsLineWithMissingFields() {
        assertTrue(GameEntryParser.toDocument("Some Game - genres: RPG", "2000.txt").isEmpty());
        assertTrue(GameEntryParser.toDocument("", "2000.txt").isEmpty());
        assertTrue(GameEntryParser.toDocument("Free-form sentence without structure", "2000.txt").isEmpty());
    }

    @Test
    void handlesWhitespaceVariations() {
        Optional<Document> parsed = GameEntryParser.toDocument(
                "Hades II - genres:   Roguelike Action RPG  - age: 2025 - rating: 94 - steamdeck rating: 5 ( platinum )",
                "2025.txt");

        assertTrue(parsed.isPresent());
        Map<String, Object> metadata = parsed.get().getMetadata();
        assertEquals("Hades II", metadata.get("title"));
        assertEquals("Roguelike Action RPG", metadata.get("genres"));
        assertEquals("platinum", metadata.get("steamdeck_level"));
    }
}
