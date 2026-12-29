package com.internshipradar.scoring.embedding;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.internshipradar.profile.Profile;
import com.internshipradar.scoring.KeywordScorerV1;
import com.internshipradar.scoring.Posting;
import com.internshipradar.scoring.ScoreResult;
import com.internshipradar.scoring.Scorer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * embedding-v2 (R19): how close a posting's meaning is to your resume, blended with keyword-v1.
 *
 *   Similarity  60%   cosine similarity of the resume and posting embeddings, stretched so that
 *                     LOW (unrelated) gives 0 and HIGH (very close) gives 100
 *   Keywords    40%   the keyword-v1 score, so skills, location and graduation year still count
 *
 * Hard filters are the same as keyword-v1's: a posting it excludes is excluded here too.
 * Only internships are embedded (R9 ranks internships); other postings keep their keyword-v1 score.
 * The resume's embedding is kept only in memory (keyed by a hash of the text), never stored or logged.
 */
@Component
public class EmbeddingScorerV2 implements Scorer {

    static final String VERSION = "embedding-v2";
    // nomic-embed-text gives resume-to-posting similarities between about 0.45 and 0.70; on real data
    // the middle 80% was 0.52 to 0.59. Stretching 0.50..0.65 to 0..1 lets that spread move the score.
    static final double LOW = 0.50;
    static final double HIGH = 0.65;
    static final double SIMILARITY_WEIGHT = 0.6;
    private static final int MAX_QUERY_CHARS = 8000;
    private static final Logger log = LoggerFactory.getLogger(EmbeddingScorerV2.class);

    private final EmbeddingProvider provider;
    private final PostingEmbeddings postings;
    private final KeywordScorerV1 keyword;

    /** Profile text hash -> embedding, for the most recent profiles. */
    private final Map<String, float[]> profileVectors = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, float[]> eldest) {
            return size() > 500;
        }
    };

    public EmbeddingScorerV2(EmbeddingProvider provider, PostingEmbeddings postings, KeywordScorerV1 keyword) {
        this.provider = provider;
        this.postings = postings;
        this.keyword = keyword;
    }

    @Override
    public String version() {
        return VERSION;
    }

    @Override
    public boolean prepare(List<Posting> postingList, Collection<Profile> profiles) {
        if (!provider.enabled()) {
            return false;
        }
        try {
            postings.ensure(postingList.stream().filter(Posting::internship).toList());
            List<String> missing = new ArrayList<>();
            for (Profile profile : profiles) {
                String text = queryText(profile);
                if (!text.isBlank() && cached(key(text)) == null && !missing.contains(text)) {
                    missing.add(text);
                }
            }
            if (!missing.isEmpty()) {
                List<float[]> vectors = provider.embed(missing);
                synchronized (profileVectors) {
                    for (int i = 0; i < missing.size(); i++) {
                        profileVectors.put(key(missing.get(i)), vectors.get(i));
                    }
                }
            }
            return true;
        } catch (EmbeddingProvider.EmbeddingException e) {
            log.warn("embedding-v2 skipped this time: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public ScoreResult score(Profile profile, Posting posting) {
        ScoreResult base = keyword.score(profile, posting);
        if (base.excluded()) {
            return base;
        }
        if (!posting.internship()) {
            List<String> reasons = new ArrayList<>(List.of("Keyword score only (not an internship)"));
            reasons.addAll(base.reasons());
            return ScoreResult.scored(base.score(), reasons);
        }
        String text = queryText(profile);
        float[] profileVector = text.isBlank() ? null : cached(key(text));
        float[] postingVector = postings.get(posting.id());
        if (profileVector == null || postingVector == null) {
            List<String> reasons = new ArrayList<>(List.of("Add resume text to compare meaning, not just keywords"));
            reasons.addAll(base.reasons());
            return ScoreResult.scored(base.score(), reasons);
        }
        double similarity = Vectors.cosine(profileVector, postingVector);
        double stretched = Math.max(0, Math.min(1, (similarity - LOW) / (HIGH - LOW)));
        int score = (int) Math.round(100 * SIMILARITY_WEIGHT * stretched + (1 - SIMILARITY_WEIGHT) * base.score());

        List<String> reasons = new ArrayList<>();
        reasons.add(String.format(Locale.ROOT, "%s your resume (similarity %.2f)",
                stretched >= 0.5 ? "Close to" : "Not very close to", similarity));
        reasons.addAll(base.reasons());
        return ScoreResult.scored(score, reasons);
    }

    /** Drop the in-memory embedding of this profile's text, e.g. when the account is deleted. */
    public void forget(Profile profile) {
        String text = queryText(profile);
        if (!text.isBlank()) {
            synchronized (profileVectors) {
                profileVectors.remove(key(text));
            }
        }
    }

    /** What represents the user: resume, skills and keywords. The prefix is how nomic-embed-text marks a query. */
    static String queryText(Profile profile) {
        StringBuilder text = new StringBuilder(profile.resumeText().strip());
        if (!profile.skills().isEmpty()) {
            text.append("\nSkills: ").append(String.join(", ", profile.skills()));
        }
        if (!profile.includeKeywords().isEmpty()) {
            text.append("\nLooking for: ").append(String.join(", ", profile.includeKeywords()));
        }
        String body = text.toString().strip();
        if (body.isEmpty()) {
            return "";
        }
        return "search_query: " + (body.length() > MAX_QUERY_CHARS ? body.substring(0, MAX_QUERY_CHARS) : body);
    }

    private String key(String text) {
        return PostingEmbeddings.sha256(provider.model() + "\n" + text);
    }

    private float[] cached(String key) {
        synchronized (profileVectors) {
            return profileVectors.get(key);
        }
    }
}
