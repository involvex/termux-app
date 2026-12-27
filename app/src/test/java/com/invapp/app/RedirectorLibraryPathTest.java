package com.invapp.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Mirrors {@code path_list_has_dir} in redirector.c: {@code …/usr/lib} must be a
 * full colon-separated element, not a substring of {@code …/usr/libexec/…}.
 */
public class RedirectorLibraryPathTest {

    static boolean pathListHasDir(String list, String dir) {
        if (list == null || dir == null || dir.isEmpty()) {
            return false;
        }
        int dlen = dir.length();
        int i = 0;
        while (i < list.length()) {
            if (list.startsWith(dir, i)) {
                int end = i + dlen;
                if (end == list.length() || list.charAt(end) == ':') {
                    return true;
                }
            }
            int colon = list.indexOf(':', i);
            if (colon < 0) {
                break;
            }
            i = colon + 1;
        }
        return false;
    }

    @Test
    public void libexecProotLibs_doesNotCountAsPrefixLib() {
        String prefixLib = "/data/data/com.involvex.termux_app/files/usr/lib";
        String leaked = prefixLib + "exec/proot-libs";
        assertFalse(pathListHasDir(leaked, prefixLib));
        assertTrue(pathListHasDir(prefixLib, prefixLib));
        assertTrue(pathListHasDir(prefixLib + ":/system/lib", prefixLib));
        assertTrue(pathListHasDir("/system/lib:" + prefixLib, prefixLib));
        assertFalse(pathListHasDir(leaked + ":/system/lib", prefixLib));
    }
}
