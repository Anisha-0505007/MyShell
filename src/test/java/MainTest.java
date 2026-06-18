import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class MainTest {
    @Test
    public void testGetFilenameCompletionPrefix_noSpace() {
        assertEquals("re", Main.getFilenameCompletionPrefix("cat re"));
        assertEquals("foo", Main.getFilenameCompletionPrefix("foo"));
    }

    @Test
    public void testGetFilenameCompletionPrefix_trailingSpace() {
        assertEquals("", Main.getFilenameCompletionPrefix("cat "));
    }

    @Test
    public void testGetFilenameMatches_currentDirectory() throws Exception {
        File tempDir = new File(System.getProperty("java.io.tmpdir"), "codecrafters-shell-test-dir");
        tempDir.mkdirs();
        tempDir.deleteOnExit();

        File fileA = new File(tempDir, "readme.txt");
        File fileB = new File(tempDir, "report.log");
        File fileC = new File(tempDir, "other.txt");
        fileA.createNewFile();
        fileB.createNewFile();
        fileC.createNewFile();
        fileA.deleteOnExit();
        fileB.deleteOnExit();
        fileC.deleteOnExit();

        Set<String> matches = Main.getFilenameMatches(tempDir, "re");
        assertTrue(matches.contains("readme.txt"));
        assertTrue(matches.contains("report.log"));
        assertFalse(matches.contains("other.txt"));
        assertEquals(2, matches.size());
    }
}
