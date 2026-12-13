package com.clinai.ai;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.util.*;

@Service
public class ProtocolRetrievalService {
    private final JdbcTemplate jdbc;
    public ProtocolRetrievalService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<ProtocolReference> retrieve(UUID studyId, String query, int limit) {
        String safeQuery = query == null ? "" : query.trim();
        if (safeQuery.isBlank()) return List.of();
        return jdbc.query("""
            SELECT id, document_code, document_title, section_reference, chunk_text,
                   ts_rank(to_tsvector('english', chunk_text), plainto_tsquery('english', ?)) AS rank
            FROM protocol_reference_chunks
            WHERE study_id=? AND approved_for_ai=true
              AND to_tsvector('english', chunk_text) @@ plainto_tsquery('english', ?)
            ORDER BY rank DESC, created_at DESC
            LIMIT ?
            """, (rs, row) -> new ProtocolReference(
                (UUID) rs.getObject("id"), rs.getString("document_code"),
                rs.getString("document_title"), rs.getString("section_reference"),
                rs.getString("chunk_text"), rs.getDouble("rank")),
            safeQuery, studyId, safeQuery, Math.max(1, Math.min(limit, 8)));
    }

    public record ProtocolReference(UUID id, String documentCode, String documentTitle,
                                    String sectionReference, String text, double relevance) {}
}
