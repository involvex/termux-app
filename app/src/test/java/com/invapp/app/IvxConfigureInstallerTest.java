package com.invapp.app;

import com.invapp.shared.termux.TermuxConstants;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class IvxConfigureInstallerTest {

    @Test
    public void version_isSemver() {
        assertTrue(IvxConfigureInstaller.VERSION.matches("\\d+\\.\\d+\\.\\d+"));
        assertTrue(IvxConfigureInstaller.version().equals(IvxConfigureInstaller.VERSION));
    }

    @Test
    public void destinations_liveUnderTheTermuxPrefix() {
        String prefix = TermuxConstants.TERMUX_PREFIX_DIR_PATH.replace('\\', '/');
        assertTrue(rel(IvxConfigureInstaller.configureFile()).startsWith(prefix));
        assertTrue(rel(IvxConfigureInstaller.doctorFile()).startsWith(prefix));
        assertTrue(rel(IvxConfigureInstaller.bannerFile()).startsWith(prefix));
        assertTrue(rel(IvxConfigureInstaller.hookFile()).startsWith(prefix));
        assertTrue(rel(IvxConfigureInstaller.networkHookFile()).startsWith(prefix));
        assertTrue(rel(IvxConfigureInstaller.completionFile()).startsWith(prefix));
        assertTrue(rel(IvxConfigureInstaller.stampFile()).startsWith(prefix));

        assertTrue(IvxConfigureInstaller.configureFile().getName().equals("ivx-configure"));
        assertTrue(IvxConfigureInstaller.setupFile().getName().equals("ivx-setup"));
        assertTrue(IvxConfigureInstaller.hermesSetupFile().getName().equals("ivx-hermes-setup"));
        assertTrue(IvxConfigureInstaller.doctorFile().getName().equals("ivx-doctor"));
        assertTrue(IvxConfigureInstaller.cleanupFile().getName().equals("ivx-cleanup"));
        assertTrue(IvxConfigureInstaller.diskAnalyzeFile().getName().equals("ivx-disk-analyze"));
        assertTrue(IvxConfigureInstaller.fixDpkgFile().getName().equals("ivx-fix-dpkg-scripts"));
        assertTrue(IvxConfigureInstaller.fixDpkgAliasFile().getName()
            .equals("invapp-fix-dpkg-scripts"));
        assertTrue(rel(IvxConfigureInstaller.bannerFile()).endsWith("lib/invapp/banner.sh"));
        assertTrue(rel(IvxConfigureInstaller.hookFile()).endsWith("etc/profile.d/invapp-banner.sh"));
        assertTrue(rel(IvxConfigureInstaller.networkHookFile())
            .endsWith("etc/profile.d/invapp-network.sh"));
        assertTrue(rel(IvxConfigureInstaller.envHookFile())
            .endsWith("etc/profile.d/invapp.sh"));
        assertTrue(rel(IvxConfigureInstaller.completionFile())
            .endsWith("etc/bash_completion.d/invapp-ivx.bash"));
    }

    @Test
    public void execAssets_useThePortableShebangMarker() {
        assertTrue(read("invapp/bin/ivx-configure").startsWith("#!@BASH@"));
        assertTrue(read("invapp/bin/ivx-setup").startsWith("#!@BASH@"));
        assertTrue(read("invapp/bin/ivx-hermes-setup").startsWith("#!@BASH@"));
        assertTrue(read("invapp/bin/ivx-doctor").startsWith("#!@BASH@"));
        assertTrue(read("invapp/bin/ivx-cleanup").startsWith("#!@BASH@"));
        assertTrue(read("invapp/bin/ivx-disk-analyze").startsWith("#!@BASH@"));
        assertTrue(read("invapp/bin/ivx-fix-dpkg-scripts").startsWith("#!@BASH@"));
        assertTrue(read("invapp/bin/invapp-fix-dpkg-scripts").startsWith("#!@BASH@"));
        assertTrue(read("invapp/bin/invapp-fix-dpkg-scripts").contains("ivx-fix-dpkg-scripts"));
    }

    @Test
    public void hermesSetup_installsCanaryAndHealsShebangs() {
        String body = read("invapp/bin/ivx-hermes-setup");
        assertTrue(body.contains("--heal-only"));
        assertTrue(body.contains("hermes-assets.nousresearch.com"));
        assertTrue(body.contains("C572B5FDD1A29CCFA9A912B6840B0848E139156D"));
        assertTrue("must use Termux sh shebang (system sh drops redirector)",
            body.contains("_hermes_termux_sh") && body.contains("_hermes_heal_cli_launcher"));
        assertTrue("shebang must be written after our→stock sed (or sed skips #! lines)",
            body.contains("/^#!/!s|") || body.contains("Shebang LAST"));
        assertTrue("must force PYTHON to $root-relative nested path",
            body.contains("PYTHON=\\\"\\$root\\\"/tools/python/data/data/")
                || body.contains("/tools/python/data/data/")
                    && body.contains("_hermes_heal_cli_launcher"));
        assertTrue("must heal LD_LIBRARY_PATH (nested node ICU + PREFIX/lib)",
            body.contains("export LD_LIBRARY_PATH=")
                && body.contains("runtime-libs/lib")
                && body.contains("${PREFIX}/lib"));
        assertTrue("must ensure host libicu for dashboard fallback",
            body.contains("libicui18n.so.79") && body.contains("libicu"));
        assertTrue(body.contains("99ivx-hermes"));
        assertTrue("apt hook must always exit 0",
            body.contains("exit 0")
                && body.contains("ivx-hermes-setup --heal-only"));
        int healGuard = body.indexOf("_ivx_heal_only_pre");
        int base64Decode = body.indexOf("base64 -d");
        int setEu = body.indexOf("set -eu");
        assertTrue("heal-only early guard must run before set -eu and base64",
            healGuard >= 0 && setEu > healGuard && base64Decode > healGuard);
        assertTrue("must offer --uninstall that drops the apt hook first",
            body.contains("--uninstall") && body.contains("rm -f \"$APT_HOOK\""));
        assertTrue("half-configured configure must drop PREFIX/bin hermes launchers",
            body.contains("_hermes_rm_launchers"));
        assertTrue("dpkg config-files residue must count as removable",
            body.contains("config-files"));
        assertFalse("must not use invalid dpkg flag --force-remove-reverts",
            body.contains("remove-reverts"));
        assertTrue("must use valid dpkg flag --force-remove-reinstreq",
            body.contains("--force-remove-reinstreq"));
        assertTrue("must clear LD_PRELOAD when removing HERMES_ROOT",
            body.contains("LD_PRELOAD= /system/bin/rm -rf \"$HERMES_ROOT\""));
        assertTrue(body.contains("Bundled interpreter missing"));
        assertTrue(body.contains("Y29tLnRlcm11eA=="));
        assertTrue("must not hardcode stock package id",
            !body.contains("com.termux"));
        String configure = read("invapp/bin/ivx-configure");
        assertTrue(configure.contains("cmd_setup hermes")
            || configure.contains("hermes|hermes-agent"));
        assertTrue(configure.contains("ivx-hermes-setup"));
        String completion = read("invapp/config/bash_completion.d/invapp-ivx.bash");
        assertTrue(completion.contains("hermes-agent"));
    }

    @Test
    public void diskAnalyze_usesDfAndDu() {
        String body = read("invapp/bin/ivx-disk-analyze");
        assertTrue(body.contains("df -h") || body.contains("df -k"));
        assertTrue(body.contains("du -sk"));
        assertTrue(body.contains("cmd_guests"));
        assertTrue(body.contains("cmd_large"));
        assertTrue(body.contains("debian-container"));
        assertTrue(body.contains("proot-distro"));
    }

    @Test
    public void cleanup_coversGlobalManagers() {
        String body = read("invapp/bin/ivx-cleanup");
        assertTrue(body.contains("list_pkg"));
        assertTrue(body.contains("list_cargo"));
        assertTrue(body.contains("list_bun"));
        assertTrue(body.contains("list_npm"));
        assertTrue(body.contains("list_pip"));
        assertTrue(body.contains("list_uv"));
        assertTrue(body.contains("bun remove -g"));
        assertTrue(body.contains("uv tool uninstall"));
    }

    @Test
    public void fixDpkg_healsFormatAndSkipsNonScripts() {
        String body = read("invapp/bin/ivx-fix-dpkg-scripts");
        assertTrue(body.contains("info/format"));
        assertTrue(body.contains("is_maint"));
        assertTrue(body.contains("printf '1\\n'"));
        assertTrue(body.contains("strip_leading_shebang")
            || body.contains("strip_accidental_shebang"));
        assertTrue("must heal *.triggers (dpkg too-long line / missing newline)",
            body.contains(".triggers"));
        assertTrue(body.contains("ensure_trailing_newline"));
        assertTrue(body.contains("heal_triggers_db")
            || body.contains("triggers_looks_corrupt"));
        assertTrue("must strip blank *.list lines (dpkg empty filename)",
            body.contains("strip_empty_list_lines"));
        assertTrue("must keep dpkg lists/status on stock com.termux paths",
            body.contains("normalize_meta_to_stock") && body.contains("s|$NEW|$OLD|g"));
        int ensureStart = body.indexOf("ensure_trailing_newline()");
        int ensureEnd = body.indexOf("strip_empty_list_lines()");
        assertTrue(ensureStart >= 0 && ensureEnd > ensureStart);
        assertFalse("ensure_trailing_newline must not call tr (OpenSSL mid-upgrade)",
            body.substring(ensureStart, ensureEnd).contains("tr -d"));
    }

    @Test
    public void hook_isInteractiveAndTermuxAgnostic() {
        String hook = read("invapp/config/profile.d/invapp-banner.sh");
        assertTrue(hook.contains("[ -t 1 ]"));
        assertTrue(hook.contains("SSH_ORIGINAL_COMMAND"));
        assertTrue(hook.contains("INVAPP_NO_BANNER"));
        assertTrue(hook.contains("return 0"));
        assertTrue(hook.contains("BASH_VERSION"));
    }

    @Test
    public void networkHook_exportsFromUserConfigOnly() {
        String hook = read("invapp/config/profile.d/invapp-network.sh");
        assertTrue(hook.contains("IVX_HTTP_PROXY"));
        assertTrue(hook.contains("IVX_ALL_PROXY"));
        assertTrue(hook.contains("IVX_GOPROXY"));
        assertTrue(hook.contains("export HTTP_PROXY"));
        assertTrue(hook.contains("export GOPROXY"));
        assertTrue("must force cgo DNS for Go on this fork",
            hook.contains("netdns=cgo"));
        assertTrue("must not scrape free proxy lists",
            !hook.contains("proxy-list") && !hook.contains("proxifly"));
        assertTrue("must source user config", hook.contains("invapp/config"));
    }

    @Test
    public void envHook_reinjectsRedirectorAfterLogin() {
        String hook = read("invapp/config/profile.d/invapp.sh");
        assertTrue(hook.contains("libinvapp-redirector.so"));
        assertTrue(hook.contains("LD_PRELOAD"));
        assertTrue(hook.contains("LD_LIBRARY_PATH"));
    }

    @Test
    public void banner_embedsRenderedPixelArt() {
        String banner = read("invapp/banner.sh");
        assertTrue("pixelfont art must be embedded", banner.contains("█ █▄ █"));
        assertTrue("must honour the off switch", banner.contains("IVX_BANNER"));
        assertTrue("must read the bun stamp, not run bun",
            banner.contains("bun.version"));
        assertTrue("no python dependency", !banner.contains("figlet_format"));
    }

    @Test
    public void configure_hasDoctorAndCompletionSurface() {
        String configure = read("invapp/bin/ivx-configure");
        assertTrue(configure.contains("cmd_doctor"));
        assertTrue(configure.contains("bash -n"));
        assertTrue(configure.contains("ivx-"));
        String completion = read("invapp/config/bash_completion.d/invapp-ivx.bash");
        assertTrue(completion.contains("complete -F _ivx_configure ivx-configure"));
        assertTrue(completion.contains("complete -F _ivx_doctor ivx-doctor"));
        assertTrue(completion.contains("complete -F _ivx_cleanup ivx-cleanup"));
        assertTrue(completion.contains("complete -F _ivx_disk_analyze ivx-disk-analyze"));
    }

    @Test
    public void configure_hasNetworkDnsAndProxySurface() {
        String configure = read("invapp/bin/ivx-configure");
        assertTrue(configure.contains("cmd_network"));
        assertTrue(configure.contains("network_dns_fix"));
        assertTrue(configure.contains("IVX_HTTP_PROXY"));
        assertTrue(configure.contains("IVX_GOPROXY"));
        assertTrue(configure.contains("doc_dns"));
        assertTrue(configure.contains("nameserver 8.8.8.8")
            || configure.contains("8.8.8.8"));
        assertTrue("must refuse free-proxy scraping",
            configure.contains("free public proxy")
                || configure.contains("NOT supported"));
        String completion = read("invapp/config/bash_completion.d/invapp-ivx.bash");
        assertTrue(completion.contains("network"));
        assertTrue(completion.contains("goproxy"));
        assertTrue(completion.contains("dns"));
    }

    @Test
    public void assets_neverHardcodeTheStockPackageId() {
        String[] assets = {
            "invapp/bin/ivx-configure",
            "invapp/bin/ivx-setup",
            "invapp/bin/ivx-hermes-setup",
            "invapp/bin/ivx-doctor",
            "invapp/bin/ivx-cleanup",
            "invapp/bin/ivx-disk-analyze",
            "invapp/bin/ivx-fix-dpkg-scripts",
            "invapp/banner.sh",
            "invapp/config/profile.d/invapp-banner.sh",
            "invapp/config/profile.d/invapp-network.sh",
            "invapp/config/profile.d/invapp.sh",
            "invapp/config/bash_completion.d/invapp-ivx.bash",
        };
        for (String asset : assets) {
            String body = read(asset);
            assertTrue(asset + " must not hardcode /data/data/com.termux",
                !body.contains("/data/data/com.termux"));
        }
        // Hermes setup builds the stock id from base64 at runtime (redirector
        // would rewrite a plain ASCII token even inside the script body).
        assertTrue("ivx-hermes-setup must not embed com.termux",
            !read("invapp/bin/ivx-hermes-setup").contains("com.termux"));
    }

    /** Path with forward slashes, so Windows JVM runs compare against Termux paths. */
    private static String rel(File file) {
        return file.getPath().replace('\\', '/');
    }

    /** Read an asset from the module dir, tolerating app/ or repo-root test cwd. */
    private static String read(String asset) {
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

    @Test
    public void readHelper_findsTheAssets() {
        assertNotNull(read("invapp/env.sh"));
    }
}
