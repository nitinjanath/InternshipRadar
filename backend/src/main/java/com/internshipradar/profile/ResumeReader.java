package com.internshipradar.profile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import com.internshipradar.web.ApiException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;

/**
 * Turns an uploaded resume file into plain text. Only the text is kept; the file is never stored.
 *
 * The type is decided by the file's first bytes, not its name: PDFs start with "%PDF" and Word .docx files
 * are zip archives ("PK"). A .docx is read without a library: its text is the w:t elements of
 * word/document.xml. Anything else must be a .txt file. Nothing here logs the text (R20).
 */
public final class ResumeReader {

    static final int MAX_CHARS = 50_000; // same limit as a pasted resume
    private static final int MAX_DOCX_XML_BYTES = 20 * 1024 * 1024; // guards against zip bombs

    private ResumeReader() {
    }

    public static String read(String filename, byte[] bytes) {
        if (bytes.length == 0) {
            throw unreadable("That file is empty.");
        }
        String name = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        String text;
        if (startsWith(bytes, "%PDF")) {
            text = pdf(bytes);
        } else if (startsWith(bytes, "PK")) {
            text = docx(bytes);
        } else if (name.endsWith(".txt")) {
            text = new String(bytes, StandardCharsets.UTF_8);
        } else if (name.endsWith(".doc")) {
            throw unsupported("Old Word .doc files can't be read. Save it as .docx or PDF and upload that.");
        } else {
            throw unsupported("Upload your resume as a PDF, Word (.docx) or .txt file.");
        }
        text = tidy(text);
        if (text.isBlank()) {
            throw unreadable("No text found in that file. If it's a scanned image, export your resume as a PDF "
                    + "from Word or Google Docs instead.");
        }
        if (text.length() > MAX_CHARS) {
            throw unreadable("That file has more than " + MAX_CHARS + " characters of text; a resume should be much shorter.");
        }
        return text;
    }

    private static String pdf(byte[] bytes) {
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true); // reading order for two-column layouts
            return stripper.getText(doc);
        } catch (InvalidPasswordException e) {
            throw unreadable("That PDF is password-protected. Upload a copy without a password.");
        } catch (IOException e) {
            throw unreadable("That PDF couldn't be read. Try exporting it again.");
        }
    }

    private static String docx(byte[] bytes) {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (entry.getName().equals("word/document.xml")) {
                    return docxText(new ByteArrayInputStream(zip.readNBytes(MAX_DOCX_XML_BYTES)));
                }
            }
        } catch (IOException | XMLStreamException e) {
            // fall through to the message below
        }
        throw unsupported("That file isn't a Word document that can be read. Upload a PDF, .docx or .txt file.");
    }

    /** Paragraphs become lines; tabs and line breaks are kept. */
    static String docxText(InputStream xml) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false); // no external entities (XXE)
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        XMLStreamReader r = factory.createXMLStreamReader(xml);
        StringBuilder out = new StringBuilder();
        boolean inText = false;
        while (r.hasNext()) {
            int event = r.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                switch (r.getLocalName()) {
                    case "t" -> inText = true;
                    case "tab" -> out.append('\t');
                    case "br", "cr" -> out.append('\n');
                    default -> { }
                }
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                switch (r.getLocalName()) {
                    case "t" -> inText = false;
                    case "p" -> out.append('\n');
                    default -> { }
                }
            } else if (inText && (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA)) {
                out.append(r.getText());
            }
        }
        return out.toString();
    }

    /** Unix line ends, no trailing spaces, at most one blank line in a row, and no NUL (Postgres rejects it). */
    static String tidy(String text) {
        return text.replace("\u0000", "")
                .replace("\r\n", "\n").replace('\r', '\n')
                .replaceAll("[ \\t\\u00A0]+\\n", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }

    private static boolean startsWith(byte[] bytes, String prefix) {
        byte[] p = prefix.getBytes(StandardCharsets.US_ASCII);
        if (bytes.length < p.length) {
            return false;
        }
        for (int i = 0; i < p.length; i++) {
            if (bytes[i] != p[i]) {
                return false;
            }
        }
        return true;
    }

    private static ApiException unsupported(String message) {
        return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, message);
    }

    private static ApiException unreadable(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, message);
    }
}
