package com.internshipradar.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextTest {

    @Test
    void htmlToTextHandlesGreenhouseEscapedHtml() {
        String escaped = "&lt;p&gt;Build &lt;strong&gt;tools&lt;/strong&gt; &amp;amp; ship.&lt;/p&gt;"
                + "&lt;ul&gt;&lt;li&gt;Java&lt;/li&gt;&lt;li&gt;SQL&lt;/li&gt;&lt;/ul&gt;";

        assertThat(Text.htmlToText(escaped)).isEqualTo("Build tools & ship.\n• Java\n• SQL");
    }

    @Test
    void htmlToTextHandlesEmptyInput() {
        assertThat(Text.htmlToText(null)).isEmpty();
        assertThat(Text.htmlToText("  ")).isEmpty();
    }

    @Test
    void normalizeCompanyIgnoresCaseSuffixesAndPunctuation() {
        assertThat(Text.normalizeCompany("Scale AI, Inc.")).isEqualTo("scale ai");
        assertThat(Text.normalizeCompany("scale ai")).isEqualTo("scale ai");
        assertThat(Text.normalizeCompany("Johnson & Johnson")).isEqualTo("johnson and johnson");
        assertThat(Text.normalizeCompany("Acme Holdings LLC")).isEqualTo("acme holdings");
    }
}
