package com.internshipradar.scoring.embedding;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Array;
import java.sql.SQLException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.internshipradar.ingest.Db;
import com.internshipradar.scoring.Posting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The embedding of every posting, computed once and kept in the posting_embeddings table, with a copy in
 * memory so scoring doesn't read the database for each posting. An embedding is computed again only when
 * the posting's text or the model changes. About 3 KB per posting, so thousands fit easily in memory.
 */
@Component
public class PostingEmbeddings {

    private static final Logger log = LoggerFactory.getLogger(PostingEmbeddings.class);
    static final int BATCH_SIZE = 32;
    // About 500 tokens. The title and the start of the description carry most of the meaning, and longer
    // texts made a first run over thousands of postings take close to an hour on a laptop.
    static final int MAX_DESCRIPTION_CHARS = 2000;
    private static final int LOG_EVERY = 500;

    private record Stored(String model, String textHash, float[] vector) {
    }

    private final JdbcClient jdbc;
    private final EmbeddingProvider provider;
    private final Clock clock;
    private final Map<Long, Stored> memory = new ConcurrentHashMap<>();

    public PostingEmbeddings(JdbcClient jdbc, EmbeddingProvider provider, Clock clock) {
        this.jdbc = jdbc;
        this.provider = provider;
        this.clock = clock;
    }

    /** What gets embedded for a posting. The prefix is how the nomic-embed-text model marks a document. */
    static String text(Posting p) {
        String description = p.descriptionOrEmpty();
        if (description.length() > MAX_DESCRIPTION_CHARS) {
            description = description.substring(0, MAX_DESCRIPTION_CHARS);
        }
        return "search_document: " + p.titleOrEmpty() + "\n" + p.company() + "\n"
                + (p.location() == null ? "" : p.location()) + "\n\n" + description;
    }

    /**
     * Make sure every given posting has an up-to-date embedding. Throws EmbeddingException if the provider
     * fails; embeddings finished before that are kept. Synchronized so two re-scores running at once (startup
     * and the first fetch) don't both send the same postings; the second waits and then finds them done.
     */
    public synchronized void ensure(List<Posting> postings) {
        String model = provider.model();
        Map<Long, String> wanted = new HashMap<>(); // posting id -> hash of the text it should have
        Map<Long, String> texts = new HashMap<>();
        for (Posting p : postings) {
            String text = text(p);
            String hash = sha256(model + "\n" + text);
            Stored stored = memory.get(p.id());
            if (stored == null || !stored.textHash().equals(hash)) {
                wanted.put(p.id(), hash);
                texts.put(p.id(), text);
            }
        }
        if (wanted.isEmpty()) {
            return;
        }
        loadFromDatabase(wanted, model);

        List<Long> missing = new ArrayList<>();
        wanted.forEach((id, hash) -> {
            Stored stored = memory.get(id);
            if (stored == null || !stored.textHash().equals(hash)) {
                missing.add(id);
            }
        });
        if (missing.isEmpty()) {
            return;
        }
        long start = System.nanoTime();
        for (int from = 0; from < missing.size(); from += BATCH_SIZE) {
            List<Long> ids = missing.subList(from, Math.min(missing.size(), from + BATCH_SIZE));
            List<float[]> vectors = provider.embed(ids.stream().map(texts::get).toList());
            for (int i = 0; i < ids.size(); i++) {
                save(ids.get(i), model, wanted.get(ids.get(i)), vectors.get(i));
            }
            int done = from + ids.size();
            if (done % LOG_EVERY < BATCH_SIZE && done < missing.size()) {
                log.info("Computed {} of {} posting embeddings so far", done, missing.size());
            }
        }
        log.info("Computed {} posting embeddings with {} in {} ms", missing.size(), model,
                (System.nanoTime() - start) / 1_000_000);
    }

    /** Forget the in-memory copies (tests empty the database between cases, which re-uses posting ids). */
    public void clearMemory() {
        memory.clear();
    }

    /** The posting's embedding, or null if ensure() hasn't produced one. */
    public float[] get(long postingId) {
        Stored stored = memory.get(postingId);
        return stored == null ? null : stored.vector();
    }

    private void loadFromDatabase(Map<Long, String> wanted, String model) {
        List<Long> ids = new ArrayList<>(wanted.keySet());
        for (int from = 0; from < ids.size(); from += 1000) {
            jdbc.sql("SELECT posting_id, text_hash, vector FROM posting_embeddings "
                            + "WHERE model = :model AND posting_id = ANY(:ids)")
                    .param("model", model)
                    .param("ids", ids.subList(from, Math.min(ids.size(), from + 1000)).toArray(Long[]::new))
                    .query((rs, n) -> {
                        memory.put(rs.getLong("posting_id"),
                                new Stored(model, rs.getString("text_hash"), toFloats(rs.getArray("vector"))));
                        return null;
                    })
                    .list();
        }
    }

    private void save(long postingId, String model, String hash, float[] vector) {
        jdbc.sql("""
                INSERT INTO posting_embeddings (posting_id, model, text_hash, vector, created_at)
                VALUES (:id, :model, :hash, :vector, :now)
                ON CONFLICT (posting_id) DO UPDATE
                SET model = EXCLUDED.model, text_hash = EXCLUDED.text_hash, vector = EXCLUDED.vector,
                    created_at = EXCLUDED.created_at
                """)
                .param("id", postingId).param("model", model).param("hash", hash)
                .param("vector", boxed(vector)).param("now", Db.ts(clock.instant()))
                .update();
        memory.put(postingId, new Stored(model, hash, vector));
    }

    private static Float[] boxed(float[] values) {
        Float[] result = new Float[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = values[i];
        }
        return result;
    }

    private static float[] toFloats(Array array) throws SQLException {
        Object[] values = (Object[]) array.getArray();
        float[] result = new float[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = ((Number) values[i]).floatValue();
        }
        return result;
    }

    static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
