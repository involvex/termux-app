package com.invapp.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.invapp.shared.termux.TermuxConstants;
import com.invapp.shared.termux.shell.TermuxShellUtils;
import com.invapp.shared.termux.shell.command.environment.TermuxShellEnvironment;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class LoginShebangHealTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    public void rewritesStockLoginShebang() {
        String in = "#!/data/data/com.termux/files/usr/bin/sh\n"
            + "export PREFIX=/data/data/com.termux/files/usr\n";
        String out = TermuxShellEnvironment.rewriteStockTermuxPackagePaths(in);
        assertTrue(out.startsWith("#!/data/data/" + TermuxConstants.TERMUX_PACKAGE_NAME
            + "/files/usr/bin/sh\n"));
        assertTrue(out.contains(TermuxConstants.TERMUX_PACKAGE_NAME));
        assertFalse(out.contains("/com.termux/"));
    }

    @Test
    public void preservesTermuxAmJavaPackage() {
        String in = "am.apk uses com.termux.termuxam.TermuxAm\n"
            + "path=/data/data/com.termux/files/usr/bin/login\n";
        String out = TermuxShellEnvironment.rewriteStockTermuxPackagePaths(in);
        assertTrue(out.contains("com.termux.termuxam.TermuxAm"));
        assertTrue(out.contains("/data/data/" + TermuxConstants.TERMUX_PACKAGE_NAME
            + "/files/usr/bin/login"));
    }

    @Test
    public void healLoginScriptFile_rewritesStockPaths() throws Exception {
        File login = tempFolder.newFile("login");
        String body = "#!/data/data/com.termux/files/usr/bin/sh\n"
            + "echo login\n";
        Files.write(login.toPath(), body.getBytes(StandardCharsets.UTF_8));
        assertTrue(TermuxShellEnvironment.healLoginScriptFile(login));
        String healed = new String(Files.readAllBytes(login.toPath()), StandardCharsets.UTF_8);
        assertTrue(healed.startsWith("#!" + TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/sh\n")
            || healed.contains(TermuxConstants.TERMUX_PACKAGE_NAME));
        assertFalse(healed.contains("/data/data/com.termux/"));
        assertFalse(TermuxShellEnvironment.healLoginScriptFile(login));
    }

    @Test
    public void healLoginScriptFile_skipsElf() throws Exception {
        File elf = tempFolder.newFile("login-elf");
        try (FileOutputStream out = new FileOutputStream(elf)) {
            out.write(new byte[] {0x7f, 'E', 'L', 'F', 0, 1, 2, 3});
        }
        assertFalse(TermuxShellEnvironment.healLoginScriptFile(elf));
    }

    @Test
    public void setupShellCommandArguments_remapsStockShebang() throws Exception {
        File script = tempFolder.newFile("login");
        Files.write(script.toPath(),
            "#!/data/data/com.termux/files/usr/bin/sh\necho hi\n"
                .getBytes(StandardCharsets.UTF_8));
        String[] args = TermuxShellUtils.setupShellCommandArguments(
            script.getAbsolutePath(), new String[] {"-l"});
        assertEquals(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/sh", args[0]);
        assertEquals(script.getAbsolutePath(), args[1]);
        assertEquals("-l", args[2]);
    }

    @Test
    public void setupShellCommandArguments_remapsMissingInterpreter() throws Exception {
        File script = tempFolder.newFile("tool");
        Files.write(script.toPath(),
            "#!/no/such/interpreter\necho hi\n".getBytes(StandardCharsets.UTF_8));
        String[] args = TermuxShellUtils.setupShellCommandArguments(
            script.getAbsolutePath(), null);
        assertEquals(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/sh", args[0]);
        assertEquals(script.getAbsolutePath(), args[1]);
    }

    @Test
    public void setupShellCommandArguments_keepsExistingInterpreter() throws Exception {
        File interp = tempFolder.newFile("mysh");
        Files.write(interp.toPath(), "fake".getBytes(StandardCharsets.UTF_8));
        File script = tempFolder.newFile("ok-script");
        String shebangPath = interp.getAbsolutePath().replace('\\', '/');
        Files.write(script.toPath(),
            ("#!" + shebangPath + "\necho hi\n").getBytes(StandardCharsets.UTF_8));
        String[] args = TermuxShellUtils.setupShellCommandArguments(
            script.getAbsolutePath(), null);
        assertEquals(script.getAbsolutePath(), args[0]);
    }

    @Test
    public void canStartLoginScript_falseWhenUnusable() throws Exception {
        File login = tempFolder.newFile("bad-login");
        Files.write(login.toPath(),
            "#!/data/data/com.termux/files/usr/bin/sh\n".getBytes(StandardCharsets.UTF_8));
        // Prefix sh is absent on the unit-test host; remap cannot run login.
        File prefixSh = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "sh");
        if (!prefixSh.canExecute()) {
            assertFalse(TermuxShellUtils.canStartLoginScript(login));
        }
    }

    @Test
    public void guestLinuxElf_detectsMuslAndGlibcInterpreters() throws Exception {
        File musl = tempFolder.newFile("guest-musl");
        Files.write(musl.toPath(), guestElf("ld-musl-x86_64.so.1"));
        File glibc = tempFolder.newFile("guest-glibc");
        Files.write(glibc.toPath(), guestElf("/lib64/ld-linux-x86-64.so.2"));
        File host = tempFolder.newFile("host-bionic");
        Files.write(host.toPath(), guestElf("/system/bin/linker64"));
        assertTrue(TermuxShellUtils.isGuestLinuxElf(musl));
        assertTrue(TermuxShellUtils.isGuestLinuxElf(glibc));
        assertFalse(TermuxShellUtils.isGuestLinuxElf(host));
        assertFalse(TermuxShellUtils.isHostRunnableFile(musl));
    }

    @Test
    public void guestLinuxSharedObject_detectsMuslNeeded() throws Exception {
        File so = tempFolder.newFile("libcrypto.so.3");
        Files.write(so.toPath(), "NEEDED libc.musl-x86_64.so.1".getBytes(StandardCharsets.US_ASCII));
        assertTrue(TermuxShellUtils.isGuestLinuxSharedObject(so));
        File bionic = tempFolder.newFile("libcrypto-bionic.so.3");
        Files.write(bionic.toPath(), "NEEDED libc.so".getBytes(StandardCharsets.US_ASCII));
        assertFalse(TermuxShellUtils.isGuestLinuxSharedObject(bionic));
    }

    @Test
    public void setupShellCommandArguments_remapsGuestInterpreter() throws Exception {
        File guestSh = tempFolder.newFile("guest-sh");
        Files.write(guestSh.toPath(), guestElf("ld-musl-x86_64.so.1"));
        File script = tempFolder.newFile("guest-login");
        String shebangPath = guestSh.getAbsolutePath().replace('\\', '/');
        Files.write(script.toPath(),
            ("#!" + shebangPath + "\necho hi\n").getBytes(StandardCharsets.UTF_8));
        String[] args = TermuxShellUtils.setupShellCommandArguments(
            script.getAbsolutePath(), null);
        assertEquals(TermuxShellUtils.hostPrefixShell(), args[0]);
        assertEquals(script.getAbsolutePath(), args[1]);
    }

    @Test
    public void canStartLoginScript_falseForGuestElf() throws Exception {
        File login = tempFolder.newFile("guest-login-elf");
        Files.write(login.toPath(), guestElf("ld-linux-x86-64.so.2"));
        login.setExecutable(true);
        assertFalse(TermuxShellUtils.canStartLoginScript(login));
    }

    private static byte[] guestElf(String interp) {
        byte[] magic = new byte[] {0x7f, 'E', 'L', 'F', 0, 1, 2, 3};
        byte[] rest = interp.getBytes(StandardCharsets.US_ASCII);
        byte[] out = new byte[magic.length + rest.length];
        System.arraycopy(magic, 0, out, 0, magic.length);
        System.arraycopy(rest, 0, out, magic.length, rest.length);
        return out;
    }

    @Test
    public void pkgHealScript_avoidsPlainStockPackageId() {
        String script = TermuxShellEnvironment.buildPkgHealScript(
            TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        assertTrue(script.startsWith("#!/system/bin/sh\n"));
        assertTrue(script.contains("INVAPP_PROOT_WRAPPER=1"));
        assertTrue(script.contains("libexec/proot-bin"));
        assertTrue("heal script must prefer /system/bin bionic tools under dpkg's empty LD_LIBRARY_PATH",
            script.contains("export PATH=\"/system/bin:/system/xbin:$PREFIX/bin\""));
        assertFalse(script.contains("com.termux"));
    }

    @Test
    public void dpkgPostInvokeCommand_neverFailsDpkg() {
        String cmd = TermuxShellEnvironment.buildDpkgPostInvokeCommand(
            TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        assertTrue(cmd.contains("invapp-pkg-heal"));
        assertTrue("missing heal script must be skipped, not exit 127",
            cmd.contains("[ -f "));
        assertTrue("hook must always exit 0 so dpkg cannot wedge on 32512",
            cmd.trim().endsWith("exit 0'"));
    }

    @Test
    public void termuxExecPrefixEnvVars_areConfiguredInProfileAndConstants() throws Exception {
        assertEquals("TERMUX__PREFIX", TermuxShellEnvironment.ENV_TERMUX_EXEC_PREFIX);
        assertEquals("TERMUX_APP__LEGACY_DATA_DIR", TermuxShellEnvironment.ENV_TERMUX_LEGACY_DATA_DIR);
        File invappSh = new File("src/main/assets/invapp/config/profile.d/invapp.sh");
        if (!invappSh.isFile()) {
            invappSh = new File("app/src/main/assets/invapp/config/profile.d/invapp.sh");
        }
        assertTrue("expected profile.d/invapp.sh asset", invappSh.isFile());
        String body = new String(Files.readAllBytes(invappSh.toPath()), StandardCharsets.UTF_8);
        assertTrue("profile.d/invapp.sh must export TERMUX__PREFIX", body.contains("export TERMUX__PREFIX="));
        assertTrue("profile.d/invapp.sh must export TERMUX_APP__LEGACY_DATA_DIR",
            body.contains("export TERMUX_APP__LEGACY_DATA_DIR="));
    }

    @Test
    public void removeStaleHermesAptHook_deletesWhenRootAndPackageAbsent() throws Exception {
        File prefix = tempFolder.newFolder("hermes-absent");
        File hook = writeHermesHook(prefix);
        TermuxShellEnvironment.removeStaleHermesAptHook(prefix.getAbsolutePath());
        assertFalse(hook.exists());
    }

    @Test
    public void removeStaleHermesAptHook_keepsWhenRootPresent() throws Exception {
        File prefix = tempFolder.newFolder("hermes-root");
        File hook = writeHermesHook(prefix);
        assertTrue(new File(prefix, "lib/hermes-agent").mkdirs());
        TermuxShellEnvironment.removeStaleHermesAptHook(prefix.getAbsolutePath());
        assertTrue(hook.isFile());
    }

    @Test
    public void removeStaleHermesAptHook_keepsWhenStatusHasHermes() throws Exception {
        File prefix = tempFolder.newFolder("hermes-status");
        File hook = writeHermesHook(prefix);
        File statusDir = new File(prefix, "var/lib/dpkg");
        assertTrue(statusDir.mkdirs());
        Files.write(new File(statusDir, "status").toPath(),
            ("Package: bash\nStatus: install ok installed\n\n"
                + "Package: hermes-agent\nStatus: install ok half-configured\n")
                .getBytes(StandardCharsets.UTF_8));
        TermuxShellEnvironment.removeStaleHermesAptHook(prefix.getAbsolutePath());
        assertTrue(hook.isFile());
    }

    @Test
    public void removeStaleHermesAptHook_deletesWhenStatusLacksHermes() throws Exception {
        File prefix = tempFolder.newFolder("hermes-status-absent");
        File hook = writeHermesHook(prefix);
        File statusDir = new File(prefix, "var/lib/dpkg");
        assertTrue(statusDir.mkdirs());
        Files.write(new File(statusDir, "status").toPath(),
            "Package: bash\nStatus: install ok installed\n".getBytes(StandardCharsets.UTF_8));
        TermuxShellEnvironment.removeStaleHermesAptHook(prefix.getAbsolutePath());
        assertFalse(hook.exists());
    }

    private static File writeHermesHook(File prefix) throws Exception {
        File hookDir = new File(prefix, "etc/apt/apt.conf.d");
        assertTrue(hookDir.mkdirs());
        File hook = new File(hookDir, "99ivx-hermes");
        Files.write(hook.toPath(),
            "DPkg::Post-Invoke { \"ivx-hermes-setup --heal-only\"; };\n"
                .getBytes(StandardCharsets.UTF_8));
        return hook;
    }
}
