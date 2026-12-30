package com.internshipradar.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.internshipradar.web.ApiException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Reading resume files: PDF, .docx and .txt, with clear messages for everything else. */
class ResumeReaderTest {

    @Test
    void readsAPdf() throws IOException {
        String text = ResumeReader.read("resume.pdf", pdf("Ada Lovelace", "Java, SQL and React"));
        assertThat(text).contains("Ada Lovelace").contains("Java, SQL and React");
    }

    @Test
    void readsADocxParagraphByParagraph() throws IOException {
        byte[] docx = docx("""
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>
                <w:p><w:r><w:t>Ada</w:t></w:r><w:r><w:t xml:space="preserve"> Lovelace</w:t></w:r></w:p>
                <w:p><w:r><w:t>Skills:</w:t><w:tab/><w:t>Java &amp; Python</w:t></w:r></w:p>
                </w:body></w:document>""");
        assertThat(ResumeReader.read("cv.docx", docx)).isEqualTo("Ada Lovelace\nSkills:\tJava & Python");
    }

    @Test
    void readsTextFilesAndTidiesThem() {
        byte[] txt = "Ada  \r\n\r\n\r\n\r\nJava\u0000\n".getBytes(StandardCharsets.UTF_8);
        assertThat(ResumeReader.read("resume.txt", txt)).isEqualTo("Ada\n\nJava");
    }

    @Test
    void docxIgnoresExternalEntities() throws IOException {
        byte[] docx = docx("""
                <?xml version="1.0"?><!DOCTYPE d [<!ENTITY x SYSTEM "file:///etc/passwd">]>
                <w:document xmlns:w="w"><w:body><w:p><w:r><w:t>Hi &x;</w:t></w:r></w:p></w:body></w:document>""");
        assertThatThrownBy(() -> ResumeReader.read("cv.docx", docx)).isInstanceOf(ApiException.class)
                .hasMessageNotContaining("root:");
    }

    @Test
    void explainsWhatItCantRead() throws IOException {
        assertRejected("photo.png", new byte[] {(byte) 0x89, 'P', 'N', 'G'}, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "PDF, Word (.docx) or .txt");
        assertRejected("old.doc", new byte[] {(byte) 0xD0, (byte) 0xCF}, HttpStatus.UNSUPPORTED_MEDIA_TYPE, ".docx or PDF");
        assertRejected("empty.pdf", new byte[0], HttpStatus.UNPROCESSABLE_ENTITY, "empty");
        assertRejected("scan.pdf", pdf(), HttpStatus.UNPROCESSABLE_ENTITY, "No text found");
        assertRejected("broken.pdf", "%PDF-1.7 nonsense".getBytes(StandardCharsets.US_ASCII), HttpStatus.UNPROCESSABLE_ENTITY, "couldn't be read");
        assertRejected("huge.txt", "a".repeat(ResumeReader.MAX_CHARS + 1).getBytes(StandardCharsets.UTF_8),
                HttpStatus.UNPROCESSABLE_ENTITY, "characters");
    }

    private static void assertRejected(String name, byte[] bytes, HttpStatus status, String message) {
        assertThatThrownBy(() -> ResumeReader.read(name, bytes))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(status))
                .hasMessageContaining(message);
    }

    /** A one-page PDF with a line per argument; no arguments gives a page with no text, like a scan. */
    static byte[] pdf(String... lines) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(doc, page)) {
                float y = 700;
                for (String line : lines) {
                    content.beginText();
                    content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    content.newLineAtOffset(72, y);
                    content.showText(line);
                    content.endText();
                    y -= 20;
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    static byte[] docx(String documentXml) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zip.write("<Types/>".getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write(documentXml.getBytes(StandardCharsets.UTF_8));
        }
        return out.toByteArray();
    }
}
