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
        assertFalse(script.contains("com.termux"));
    }
}
