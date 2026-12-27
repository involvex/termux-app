package com.invapp.app;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ResourceScriptsInstallerTest {

    @Test
    public void catalog_hasSevenHelpers() {
        String[] ids = ResourceScriptsInstaller.allScriptIds();
        assertEquals(7, ids.length);
        assertEquals(ResourceScriptsInstaller.ID_LINUX, ids[0]);
        assertEquals(ResourceScriptsInstaller.ID_CATALOG, ids[6]);
    }

    @Test
    public void scriptBodies_haveShebangMarkerPathAndRedirector() {
        for (String id : ResourceScriptsInstaller.allScriptIds()) {
            String body = readHelper(id);
            assertNotNull(id, body);
            assertTrue(id, body.startsWith("#!"));
            assertTrue(id, body.contains("# invapp-resource: " + id));
            assertTrue(id, body.contains("env.sh"));
            assertTrue(id, body.contains("libinvapp-redirector.so"));
            assertFalse(id, body.contains("/data/data/com.termux"));
            assertFalse(id, body.contains("tmux new"));
            assertFalse(id, body.contains("pkg install tmux"));
        }
    }

    @Test
    public void linuxBody_prootContainerWithoutTopLevelUnset() {
        String body = readHelper(ResourceScriptsInstaller.ID_LINUX);
        assertNotNull(body);
        assertTrue(body.contains("proot"));
        assertTrue(body.contains("images.linuxcontainers.org"));
        assertTrue(body.contains("debian-container"));
        assertTrue(body.contains("xz -t"));
        assertTrue(body.contains("--link2symlink"));
        // Redirector preserved at top level; run.sh uses LD_PRELOAD= (empty).
        assertTrue(body.contains("REDIRECTOR_SO"));
        assertFalse(body.contains("com.termux.ultra"));
    }

    @Test
    public void pythonBody_pkgPythonAndVenv() {
        String body = readHelper(ResourceScriptsInstaller.ID_PYTHON);
        assertNotNull(body);
        assertTrue(body.contains("pkg install -y python"));
        assertTrue(body.contains("python -m pip"));
        assertTrue(body.contains("--venv"));
    }

    @Test
    public void qemuBody_nativePkgsOnlyNoImageDownload() {
        String body = readHelper(ResourceScriptsInstaller.ID_QEMU);
        assertNotNull(body);
        assertTrue(body.contains("qemu-system-aarch64"));
        assertTrue(body.contains("qemu-utils"));
        assertFalse(body.contains("debian-12-genericcloud"));
        assertFalse(body.contains("cloud.debian.org"));
    }

    @Test
    public void bunBody_androidFilters() {
        String body = readHelper(ResourceScriptsInstaller.ID_BUN);
        assertNotNull(body);
        assertTrue(body.contains("libexec/bun"));
        assertTrue(body.contains("--version"));
        assertTrue(body.contains("--os=android"));
        assertTrue(body.contains("bun-doctor"));
    }

    @Test
    public void aiBody_healthHints() {
        String body = readHelper(ResourceScriptsInstaller.ID_AI);
        assertNotNull(body);
        assertTrue(body.contains("opencode-setup"));
        assertTrue(body.contains("opencode-fix-net"));
        assertTrue(body.contains("opencode-native"));
        assertTrue(body.contains("opencode-cli"));
        assertTrue(body.contains("td-ai"));
        assertTrue(body.contains("4000"));
        assertTrue(body.contains("grok-setup"));
        assertTrue(body.contains("/sdcard/.grokdns"));
    }

    @Test
    public void litertBody_nativeAndroidWheelNoUvNoProot() {
        String body = readHelper(ResourceScriptsInstaller.ID_LITERT);
        assertNotNull(body);
        assertTrue(body.contains("litert-lm-api"));
        assertTrue(body.contains("android_23_arm64_v8a"));
        assertTrue(body.contains("site-packages"));
        // Engine wheel is resolved from PyPI JSON and extracted manually.
        assertTrue(body.contains("zipfile.ZipFile"));
        // No uv (glibc python breaks under the path remapper) and no proot.
        assertFalse(body.contains("uv tool"));
        assertFalse(body.contains("proot-distro"));
        // hf-xet has no Android wheel — hub must install without it.
        assertTrue(body.contains("HF_HUB_DISABLE_XET"));
        assertTrue(body.contains("--no-deps huggingface_hub"));
        // Never hardcodes the upstream package id.
        assertFalse(body.contains("/data/data/com.termux"));
        // Passthrough entrypoint exists and goes through the wrapper (which
        // preloads the GL stubs), not the bare venv script.
        assertTrue(body.contains("\"$PREFIX/bin/litert-lm\" \"$@\""));
        // Android GL stubs: engine dlopen fails without them (vendor symbol
        // android::egl_get_connection is unreachable from an app process).
        assertTrue(body.contains("GL_DIR=\"$PREFIX/lib/litert-lm-gl\""));
        assertTrue(body.contains("LD_PRELOAD="));
        assertTrue(body.contains("libGLESv3.so"));
        assertTrue(body.contains("generated by td-resource-litert-lm"));
        // CLI probe is a hard requirement again (no soft pass on GL errors).
        assertFalse(body.contains("trying run mode instead"));
        // Android python has no os.link; `litert-lm import` needs it for the
        // model hardlink, so the installer ships a shim + .pth.
        assertTrue(body.contains("invapp_android_compat"));
        assertTrue(body.contains("invapp-android.pth"));
        assertTrue(body.contains("linkat"));
        // Termux strips ensurepip's bundled wheels, and a failing ensurepip
        // aborts venv creation before --system-site-packages is recorded, so
        // both flags are mandatory together; pip arrives via pkg + the venv.
        assertTrue(body.contains("--without-pip --system-site-packages"));
        assertTrue(body.contains("-m pip --version"));
        // huggingface_hub 2.x hard-requires httpx2 (pure python).
        assertTrue(body.contains("httpx2"));
    }

    @Test
    public void scriptFile_isUnderPrefixBin() {
        String path = ResourceScriptsInstaller.scriptFile(
            ResourceScriptsInstaller.ID_LINUX).getAbsolutePath().replace('\\', '/');
        assertTrue(path.contains("/bin/"));
        assertTrue(path.endsWith(ResourceScriptsInstaller.ID_LINUX));
    }

    @Test
    public void resourceAsset_isUnderInvappBin() {
        assertEquals("invapp/bin/td-resource-linux",
            ResourceScriptsInstaller.resourceAsset(ResourceScriptsInstaller.ID_LINUX));
        assertEquals("invapp/bin/td-resource",
            ResourceScriptsInstaller.resourceAsset(ResourceScriptsInstaller.ID_CATALOG));
    }

    @Test
    public void linuxBody_resolvesBuildFromSimplestreamsIndex() {
        String body = readHelper(ResourceScriptsInstaller.ID_LINUX);
        assertTrue(body.contains("streams/v1/images.json"));
    }

    @Test
    public void linuxBody_imageUrlContainsReleaseSegment() {
        String body = readHelper(ResourceScriptsInstaller.ID_LINUX);
        assertTrue(body.contains("$rel/$IMG_ARCH"));
    }

    @Test
    public void linuxBody_doesNotGuessTodaysDate() {
        String body = readHelper(ResourceScriptsInstaller.ID_LINUX);
        assertFalse(body.contains("DATE=$(date"));
        assertFalse(body.contains("$IMG_ARCH/default/$DATE"));
    }

    @Test
    public void linuxBody_aptSourcesFollowWinningRelease() {
        String body = readHelper(ResourceScriptsInstaller.ID_LINUX);
        assertTrue(body.contains("\"deb $MIRROR $rel main universe\""));
    }

    @Test
    public void linuxBody_guardsAgainstPipProotShim() {
        String body = readHelper(ResourceScriptsInstaller.ID_LINUX);
        assertTrue(body.contains("reinstalling proot"));
        assertTrue(body.contains("7f 45 4c 46"));
        assertTrue(body.contains("pip uninstall proot"));
        assertTrue(body.contains("INVAPP_PROOT_WRAPPER=1"));
        assertTrue("wrapper stub without ELF is not installed proot",
            body.contains("_proot_ready"));
        assertTrue(body.contains("libexec/proot-bin"));
    }

    @Test
    public void linuxBody_forkSafeExtractAndRun() {
        String body = readHelper(ResourceScriptsInstaller.ID_LINUX);
        assertTrue(body.contains("LD_PRELOAD="));
        assertTrue("host bash needs Termux libs (preserve existing path)",
            body.contains("LD_LIBRARY_PATH=\"$PREFIX/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}\""));
        assertTrue("isolated runner uses proot-libs, not full $PREFIX/lib",
            body.contains("LD_LIBRARY_PATH=\"\\$PROOT_LIBS\""));
        assertTrue(body.contains("PROOT_LOADER"));
        assertTrue(body.contains("libexec/proot-bin"));
        assertTrue(body.contains("no bin/sh"));
        assertTrue("clamp absolute guest /usr into ROOTFS",
            body.contains("-b $ROOTFS/$_d:/$_d"));
        assertTrue(body.contains("refusing to extract into PREFIX"));
        assertTrue("fallback tar must not let the redirector map /usr onto PREFIX",
            body.contains("env LD_PRELOAD= LD_LIBRARY_PATH="));
        assertTrue(body.contains("extract overwrote host bash"));
        String env = readAsset("invapp/env.sh");
        assertTrue(env.contains("-b $_dest/$_d:/$_d"));
        assertTrue(env.contains("refusing to extract into PREFIX"));
        assertTrue(env.contains("env LD_PRELOAD= \"$_tar_bin\""));
        assertTrue(body.contains("write_run_sh"));
        assertTrue("Termux bash shebang for run.sh",
            body.contains("#!$PREFIX/bin/bash"));
        assertTrue(body.contains("/usr/bin/env -i"));
        assertFalse(body.contains("unset LD_PRELOAD"));
        assertFalse("must not clear host LD_LIBRARY_PATH entirely",
            body.contains("LD_LIBRARY_PATH= PROOT")
                || body.contains("LD_LIBRARY_PATH=\\ PROOT"));
    }

    private static String readHelper(String id) {
        return readAsset(ResourceScriptsInstaller.resourceAsset(id));
    }

    private static String readAsset(String asset) {
        String[] roots = {"src/main/assets", "app/src/main/assets", "../app/src/main/assets"};
        for (String root : roots) {
            File file = new File(root, asset);
            if (file.isFile()) {
                try {
                    return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                } catch (IOException e) {
                    fail("cannot read " + file + ": " + e.getMessage());
                }
            }
        }
        fail("asset not found: " + asset);
        return null;
    }
}
