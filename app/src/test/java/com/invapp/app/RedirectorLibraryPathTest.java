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

    /**
     * Mirrors {@code redirect_path} in redirector.c: only absolute paths may
     * be rewritten, and prefix checks must respect path boundaries.
     */
    static String redirectPath(String path) {
        if (path == null || !path.startsWith("/")) {
            return path;
        }
        String newPrefix = "/data/data/com.involvex.termux_app";
        String newUsr = newPrefix + "/files/usr";
        String oldData = "data/data/com.termux";
        String oldUser = "data/user/0/com.termux";

        int i = 0;
        while (i < path.length() && path.charAt(i) == '/') {
            i++;
        }
        String p = path.substring(i);
        if (p.startsWith(oldData)
                && (p.length() == oldData.length() || p.charAt(oldData.length()) == '/')) {
            return newPrefix + p.substring(oldData.length());
        }
        if (p.startsWith(oldUser)
                && (p.length() == oldUser.length() || p.charAt(oldUser.length()) == '/')) {
            return newPrefix + p.substring(oldUser.length());
        }
        if (p.equals("usr")) {
            return newUsr;
        }
        if (p.startsWith("usr/")) {
            return newUsr + p.substring(3);
        }
        return path;
    }

    @Test
    public void redirectPath_leavesRelativePathsUntouched() {
        // rm -rf calls openat(dirfd, "usr", ...) inside nested Hermes trees.
        assertTrue("usr".equals(redirectPath("usr")));
        assertTrue("./usr".equals(redirectPath("./usr")));
        assertTrue("usr/bin/env".equals(redirectPath("usr/bin/env")));
        assertTrue("data/data/com.termux/files/usr".equals(
            redirectPath("data/data/com.termux/files/usr")));
        assertTrue("data/user/0/com.termux/files/usr".equals(
            redirectPath("data/user/0/com.termux/files/usr")));
    }

    @Test
    public void redirectPath_rewritesAbsolutePathsWithBoundaries() {
        String newPrefix = "/data/data/com.involvex.termux_app";
        assertTrue((newPrefix + "/files/usr").equals(redirectPath("/usr")));
        assertTrue((newPrefix + "/files/usr/bin/ischroot").equals(redirectPath("/usr/bin/ischroot")));
        assertTrue((newPrefix + "/files/usr").equals(redirectPath("//usr")));
        assertTrue("/usrfoo".equals(redirectPath("/usrfoo")));
        assertTrue((newPrefix + "/files/usr").equals(
            redirectPath("/data/data/com.termux/files/usr")));
        assertTrue((newPrefix + "/files/usr").equals(
            redirectPath("/data/user/0/com.termux/files/usr")));
        assertTrue("/data/data/com.termuxfoo/files".equals(
            redirectPath("/data/data/com.termuxfoo/files")));
    }
}
