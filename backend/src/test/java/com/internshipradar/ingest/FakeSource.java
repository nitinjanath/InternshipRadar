package com.internshipradar.ingest;

import java.util.List;

/** A source for tests: returns a fixed list of postings, or fails, as the test chooses. */
public class FakeSource implements PostingSource {

    private final String id;
    private List<RawPosting> postings;
    private SourceException failure;
    public int fetchCount;

    public FakeSource(String id, List<RawPosting> postings) {
        this.id = id;
        this.postings = postings;
    }

    public static FakeSource failing(String id, String message) {
        FakeSource source = new FakeSource(id, List.of());
        source.failure = new SourceException(message, "<html>raw error page</html>");
        return source;
    }

    public void setPostings(List<RawPosting> postings) {
        this.postings = postings;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public List<RawPosting> fetch() throws SourceException {
        fetchCount++;
        if (failure != null) {
            throw failure;
        }
        return postings;
    }

    public static RawPosting posting(String externalId, String company, String title) {
        return new RawPosting(externalId, company, title, "New York, NY", "Description of " + title,
                "https://example.com/jobs/" + externalId, null);
    }
}
