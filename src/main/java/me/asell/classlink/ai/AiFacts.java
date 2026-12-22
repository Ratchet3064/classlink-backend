package me.asell.classlink.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;

/**
 * Helpers for the facts sent to the AI. The rule: only what the text needs. A first name, never the
 * full name, student code, phone, school, parent or anyone else's name.
 */
public final class AiFacts {

    private AiFacts() {
    }

    /**
     * The first real name: "K. A. Kasun Perera" -> "Kasun" (Sri Lankan names often start with
     * initials). Falls back to the first word.
     */
    public static String firstName(String fullName) {
        String[] words = fullName.trim().split("\\s+");
        for (String word : words) {
            if (!word.contains(".") && word.length() > 1) {
                return word;
            }
        }
        return words[0];
    }

    /** Grades 12 and 13 study for the A/L, the rest for the O/L. */
    public static String examLevel(int grade) {
        return grade >= 12 ? "G.C.E. A/L" : "G.C.E. O/L";
    }

    /** The facts as JSON: sent to the AI and stored with the draft, exactly the same text. */
    public static String json(ObjectMapper objectMapper, Map<String, Object> facts) {
        try {
            return objectMapper.writeValueAsString(facts);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write the AI facts", e);
        }
    }
}
