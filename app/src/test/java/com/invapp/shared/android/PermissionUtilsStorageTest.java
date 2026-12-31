package com.invapp.shared.android;

import android.Manifest;
import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PermissionUtilsStorageTest {

    @Test
    public void matrixLegacyPathBelowApi30() {
        assertFalse(PermissionUtils.isStorageGranted(28, false, true));
        assertTrue(PermissionUtils.isStorageGranted(28, true, false));
        assertFalse(PermissionUtils.isStorageGranted(29, false, true));
        assertTrue(PermissionUtils.isStorageGranted(29, true, false));
    }

    @Test
    public void matrixAllFilesAccessFromApi30() {
        assertFalse(PermissionUtils.isStorageGranted(30, true, false));
        assertTrue(PermissionUtils.isStorageGranted(30, false, true));
        assertFalse(PermissionUtils.isStorageGranted(35, true, false));
        assertTrue(PermissionUtils.isStorageGranted(35, false, true));
    }

    @Test
    @Config(sdk = 28)
    public void legacyDeniedWithoutGrant() {
        assertFalse(PermissionUtils.checkStoragePermission(
            RuntimeEnvironment.getApplication()));
        assertTrue(PermissionUtils.isLegacyExternalStoragePossible(
            RuntimeEnvironment.getApplication()));
    }

    @Test
    @Config(sdk = 28)
    public void legacyGrantedWhenReadAndWriteGranted() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE);
        assertTrue(PermissionUtils.checkStoragePermission(
            RuntimeEnvironment.getApplication()));
    }

    @Test
    @Config(sdk = 29)
    public void android10StillUsesLegacyGrant() {
        assertTrue(Build.VERSION.SDK_INT < Build.VERSION_CODES.R);
        assertFalse(PermissionUtils.checkStoragePermission(
            RuntimeEnvironment.getApplication()));
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE);
        assertTrue(PermissionUtils.checkStoragePermission(
            RuntimeEnvironment.getApplication()));
    }

    @Test
    @Config(sdk = 30)
    public void api30DoesNotUseLegacyPath() {
        assertFalse(PermissionUtils.isLegacyExternalStoragePossible(
            RuntimeEnvironment.getApplication()));
        // Live Environment.isExternalStorageManager() crashes under Robolectric 4.10.
        // The API 30+ grant itself is covered by matrixAllFilesAccessFromApi30.
        assertFalse(PermissionUtils.isStorageGranted(30, true, false));
        assertTrue(PermissionUtils.isStorageGranted(30, false, true));
    }
}
