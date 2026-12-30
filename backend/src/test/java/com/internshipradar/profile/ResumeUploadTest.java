package com.internshipradar.profile;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.LinkedMultiValueMap;

/** POST /api/profile/resume: saves the file's text, keeps the rest of the profile, never stores the file. */
@IntegrationTest
class ResumeUploadTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;

    @Test
    void uploadingAPdfReplacesOnlyTheResumeText() throws Exception {
        DatabaseCleaner.clean(jdbc);
        TestApi api = new TestApi(http);
        TestApi.Session ada = api.register("ada@example.com");
        api.saveProfile(ada, new Profile("old text", List.of("Go"), List.of("Remote"), 2029, null, List.of(), List.of(), 80, 5));

        ResponseEntity<Profile> saved = upload(ada, "resume.pdf", ResumeReaderTest.pdf("Ada Lovelace", "Java and Kafka"), Profile.class);

        assertThat(saved.getStatusCode()).isEqualTo(HttpStatus.OK);
        Profile now = api.get(ada, "/api/profile", Profile.class).getBody();
        assertThat(now.resumeText()).contains("Java and Kafka").doesNotContain("old text");
        assertThat(now.skills()).containsExactly("Go");
        assertThat(now.alertThreshold()).isEqualTo(80);
    }

    @Test
    void badFilesGetAClearMessageAndChangeNothing() {
        DatabaseCleaner.clean(jdbc);
        TestApi api = new TestApi(http);
        TestApi.Session ada = api.register("ada@example.com");

        ResponseEntity<String> png = upload(ada, "me.png", new byte[] {(byte) 0x89, 'P', 'N', 'G'}, String.class);
        assertThat(png.getStatusCode()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(png.getBody()).contains("PDF, Word (.docx) or .txt");

        ResponseEntity<String> big = upload(ada, "big.txt", new byte[6 * 1024 * 1024], String.class);
        assertThat(big.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);

        assertThat(upload(null, "r.txt", "Java".getBytes(), String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(api.get(ada, "/api/profile", Profile.class).getBody().resumeText()).isEmpty();
    }

    private <T> ResponseEntity<T> upload(TestApi.Session session, String filename, byte[] bytes, Class<T> type) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (session != null) {
            headers.add(HttpHeaders.COOKIE, session.cookie());
        }
        var body = new LinkedMultiValueMap<String, Object>();
        body.add("file", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        });
        return http.exchange("/api/profile/resume", HttpMethod.POST, new HttpEntity<>(body, headers), type);
    }
}
