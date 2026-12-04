package org.localroute.app.update;

import org.junit.Test;

import java.io.File;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * 残留安装包的清理名单：只挑 legion-*.apk，保留正在待安装的那一份。
 */
public class UpdateManagerCleanupTest {

    private static File file(String name) {
        return new File("/storage/emulated/0/Android/data/org.localroute.app/files/Download",
                name);
    }

    @Test
    public void picksEveryLegionApk() {
        List<File> stale = UpdateManager.staleInstallerFiles(new File[]{
                file("legion-0.14.3.apk"),
                file("legion-0.14.5.apk")}, null);
        assertEquals(2, stale.size());
        assertEquals("legion-0.14.3.apk", stale.get(0).getName());
        assertEquals("legion-0.14.5.apk", stale.get(1).getName());
    }

    @Test
    public void keepsPendingInstaller() {
        File keep = file("legion-0.14.5.apk");
        List<File> stale = UpdateManager.staleInstallerFiles(new File[]{
                file("legion-0.14.3.apk"), keep}, keep.getAbsolutePath());
        assertEquals(1, stale.size());
        assertEquals("legion-0.14.3.apk", stale.get(0).getName());
    }

    @Test
    public void ignoresUnrelatedFiles() {
        List<File> stale = UpdateManager.staleInstallerFiles(new File[]{
                file("notes.txt"),
                file("backup.apk"),
                file("legion-config.json"),
                file("legion-0.14.5.apk.bak")}, null);
        assertTrue(stale.isEmpty());
    }

    @Test
    public void handlesNullListAndNullEntries() {
        assertTrue(UpdateManager.staleInstallerFiles(null, null).isEmpty());
        List<File> stale = UpdateManager.staleInstallerFiles(
                new File[]{null, file("legion-0.14.5.apk")}, null);
        assertEquals(1, stale.size());
        assertEquals("legion-0.14.5.apk", stale.get(0).getName());
    }
}
