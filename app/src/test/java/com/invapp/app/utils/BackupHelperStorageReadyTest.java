package com.invapp.app.utils;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BackupHelperStorageReadyTest {

    @Rule
    public TemporaryFolder tempFolder = new TemporaryFolder();

    @Test
    @Config(sdk = 28)
    public void legacyReadyWhenSharedDirIsWritable() throws Exception {
        File shared = tempFolder.newFolder("shared");
        assertTrue(shared.canWrite());
        assertTrue(BackupHelper.isSharedStorageReady(shared, false, false));
    }

    @Test
    @Config(sdk = 30)
    public void api30NotReadyWithoutAllFilesAccess() throws Exception {
        File shared = tempFolder.newFolder("shared");
        assertTrue(shared.canWrite());
        assertFalse(BackupHelper.isSharedStorageReady(shared, true, false));
    }

    @Test
    @Config(sdk = 30)
    public void api30ReadyOnlyWhenManagerGrantedAndSharedWritable() throws Exception {
        File shared = tempFolder.newFolder("shared");
        assertTrue(shared.canWrite());
        assertTrue(BackupHelper.isSharedStorageReady(shared, true, true));
        assertFalse(BackupHelper.isSharedStorageReady(shared, true, false));
    }

    @Test
    public void missingOrUnwritableSharedIsNotReady() throws Exception {
        File missing = new File(tempFolder.getRoot(), "missing-shared");
        assertFalse(BackupHelper.isSharedStorageReady(missing, false, true));

        File shared = tempFolder.newFolder("readonly-shared");
        // Windows may ignore setWritable(false); only assert when the probe sticks.
        if (shared.setWritable(false) && !shared.canWrite()) {
            assertFalse(BackupHelper.isSharedStorageReady(shared, false, true));
        }
    }
}
