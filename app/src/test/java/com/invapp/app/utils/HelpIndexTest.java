package com.invapp.app.utils;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HelpIndexTest {

    @Test
    public void resolvePageId_acceptsKnownPages() {
        assertEquals("install", HelpIndex.resolvePageId("install"));
        assertEquals("troubleshooting", HelpIndex.resolvePageId("Troubleshooting.md"));
        assertEquals("ai", HelpIndex.resolvePageId("invapp://help/ai"));
        assertEquals("grok", HelpIndex.resolvePageId("grok?x=1#top"));
        assertEquals("grok", HelpIndex.resolvePageId("cursor-agent"));
        assertEquals("run-command", HelpIndex.resolvePageId("invapp://help/run-command"));
        assertEquals(HelpIndex.PAGE_TROUBLESHOOTING,
            HelpIndex.resolvePageId("troubleshooting"));
        // Pages added for full docs/ ↔ assets/help/ parity (Phase 28).
        assertEquals("index", HelpIndex.resolvePageId("index.md"));
        assertEquals("about", HelpIndex.resolvePageId("about"));
        assertEquals("litert", HelpIndex.resolvePageId("litert.md"));
        assertEquals("nethunter", HelpIndex.resolvePageId("nethunter"));
        assertEquals("docker", HelpIndex.resolvePageId("docker.md"));
        assertEquals("dev-tools", HelpIndex.resolvePageId("dev-tools.md"));
        assertEquals("launcher", HelpIndex.resolvePageId("launcher.md"));
        assertEquals("install", HelpIndex.resolvePageId("install.md#plugins-api--widget"));
    }

    @Test
    public void pages_andTitles_coverAllShippedDocs() {
        assertEquals(15, HelpIndex.PAGES.length);
        for (String id : HelpIndex.PAGES) {
            assertEquals(id, HelpIndex.resolvePageId(id));
            assertNotEquals("missing title for " + id, id, HelpIndex.titleFor(id));
        }
    }

    @Test
    public void resolvePageId_rejectsTraversalAndUnknown() {
        assertNull(HelpIndex.resolvePageId(null));
        assertNull(HelpIndex.resolvePageId(""));
        assertNull(HelpIndex.resolvePageId("../etc/passwd"));
        assertNull(HelpIndex.resolvePageId("help/../install"));
        assertNull(HelpIndex.resolvePageId("install/../../secret"));
        assertNull(HelpIndex.resolvePageId("not-a-help-page"));
        assertNull(HelpIndex.resolvePageId("foo/bar"));
        assertNull(HelpIndex.resolvePageId("install" + (char) 0));
    }

    @Test
    public void isSafePageToken_basenameOnly() {
        assertTrue(HelpIndex.isSafePageToken("install"));
        assertTrue(HelpIndex.isSafePageToken("grok"));
        assertFalse(HelpIndex.isSafePageToken(".."));
        assertFalse(HelpIndex.isSafePageToken("a/b"));
        assertFalse(HelpIndex.isSafePageToken("a\\b"));
        assertFalse(HelpIndex.isSafePageToken("a:b"));
        assertFalse(HelpIndex.isSafePageToken("install" + (char) 0));
    }

    @Test
    public void assetPath_usesHelpDir() {
        assertEquals("help/install.md", HelpIndex.assetPath("install"));
        assertEquals("help/troubleshooting.md",
            HelpIndex.assetPath(HelpIndex.PAGE_TROUBLESHOOTING));
    }

    @Test
    public void buildIndexMarkdown_listsAllPages() {
        String md = HelpIndex.buildIndexMarkdown();
        assertTrue(md.contains("# InVxTermux Help"));
        for (String id : HelpIndex.PAGES) {
            assertTrue("missing link for " + id, md.contains("invapp://help/" + id));
            assertTrue("missing title for " + id, md.contains(HelpIndex.titleFor(id)));
        }
    }

    @Test
    public void matchesFilter_andFilteredIndex() {
        assertTrue(HelpIndex.matchesFilter("Install", "body", null));
        assertTrue(HelpIndex.matchesFilter("Install", "body", "  "));
        assertTrue(HelpIndex.matchesFilter("Install", "bun preview", "bun"));
        assertFalse(HelpIndex.matchesFilter("Install", "other", "opencode"));

        Map<String, String> bodies = new HashMap<>();
        bodies.put("ai", "OpenCode td-ai service on :4000");
        bodies.put("install", "GitHub Releases APK");
        String filtered = HelpIndex.buildFilteredIndexMarkdown("opencode", bodies);
        assertTrue(filtered.contains("invapp://help/ai"));
        assertFalse(filtered.contains("invapp://help/install"));

        String empty = HelpIndex.buildFilteredIndexMarkdown("zzzz-no-match",
            Collections.emptyMap());
        assertTrue(empty.contains("No pages matched"));
        assertNotNull(HelpIndex.titleFor(null));
    }
}
