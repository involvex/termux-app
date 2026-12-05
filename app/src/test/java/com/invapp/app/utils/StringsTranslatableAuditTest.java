package com.invapp.app.utils;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * FEAT-022c: CLI/symbol/brand strings must stay {@code translatable="false"}.
 */
public class StringsTranslatableAuditTest {

    private static final String[] MUST_BE_NON_TRANSLATABLE = {
        "application_name",
        "action_workflow_git_pull",
        "action_workflow_bun_install",
        "action_workflow_bun_dev",
        "action_workflow_more",
        "action_workflow_ai",
        "label_drag_handle",
        "status_ai_doctor_binary_none",
        "status_ai_doctor_ready",
        "status_ai_doctor_yes",
        "status_ai_doctor_no",
        "status_ai_doctor_stub_no",
        "status_bun_unknown",
        "status_bun_missing",
        "title_ai_doctor_version",
        "title_bun",
        "title_bun_doctor",
        "title_bun_upgrade_check",
        "title_tool_api",
        "title_tool_widget",
        "hint_preferred_ports",
        "hint_ai_doctor_version",
        "hint_workflow_git_url",
        "notification_preview_port_text",
    };

    @Test
    public void cliAndBrandStrings_areMarkedNonTranslatable() throws IOException {
        String xml = readAppStringsXml();
        for (String name : MUST_BE_NON_TRANSLATABLE) {
            assertHasTranslatableFalse(xml, name);
        }
        String arrays = readAppArraysXml();
        assertTrue("theme ids array must be non-translatable",
            arrays.contains("name=\"invapp_theme_ids\" translatable=\"false\""));
    }

    @Test
    public void noLocaleBundlesUntilTranslatorsExist() {
        Path valuesDe = projectRoot().resolve("app/src/main/res/values-de");
        Path valuesZh = projectRoot().resolve("app/src/main/res/values-zh");
        assertTrue("do not add values-de yet", !Files.isDirectory(valuesDe));
        assertTrue("do not add values-zh yet", !Files.isDirectory(valuesZh));
    }

    private static void assertHasTranslatableFalse(String xml, String name) {
        String needle = "name=\"" + name + "\" translatable=\"false\"";
        assertTrue("expected translatable=\"false\" on " + name, xml.contains(needle));
    }

    private static String readAppStringsXml() throws IOException {
        Path path = projectRoot().resolve("app/src/main/res/values/strings.xml");
        assertTrue("strings.xml missing: " + path, Files.isRegularFile(path));
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static String readAppArraysXml() throws IOException {
        Path path = projectRoot().resolve("app/src/main/res/values/arrays.xml");
        assertTrue("arrays.xml missing: " + path, Files.isRegularFile(path));
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static Path projectRoot() {
        Path cwd = Paths.get("").toAbsolutePath().normalize();
        if (Files.isRegularFile(cwd.resolve("app/src/main/res/values/strings.xml"))) {
            return cwd;
        }
        if (Files.isRegularFile(cwd.resolve("src/main/res/values/strings.xml"))) {
            return cwd.getParent();
        }
        // Walk up a few levels from nested cwd
        Path p = cwd;
        for (int i = 0; i < 4; i++) {
            if (Files.isRegularFile(p.resolve("app/src/main/res/values/strings.xml"))) {
                return p;
            }
            p = p.getParent();
            if (p == null) {
                break;
            }
        }
        fail("Could not locate project root from " + cwd);
        return cwd;
    }
}
