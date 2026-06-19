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

    @Test
    public void testGetFilenameMatches_nestedPath() throws Exception {
        File tempDir = new File(System.getProperty("java.io.tmpdir"), "codecrafters-shell-test-dir");
        File nestedDir = new File(tempDir, "path/to");
        nestedDir.mkdirs();
        tempDir.deleteOnExit();

        File nestedFile = new File(nestedDir, "file.txt");
        nestedFile.createNewFile();
        nestedFile.deleteOnExit();

        Set<String> matches = Main.getFilenameMatches(tempDir, "path/to/f");
        assertEquals(1, matches.size());
        assertTrue(matches.contains("path/to/file.txt"));
    }

    @Test
    public void testGetFilenameMatches_directoryCompletion() throws Exception {
        File tempDir = new File(System.getProperty("java.io.tmpdir"), "codecrafters-shell-test-dir");
        File nestedDir = new File(tempDir, "pig/dog");
        nestedDir.mkdirs();
        tempDir.deleteOnExit();

        Set<String> matchesFirst = Main.getFilenameMatches(tempDir, "p");
        assertTrue(matchesFirst.contains("pig/"));
        assertEquals(1, matchesFirst.size());

        Set<String> matchesSecond = Main.getFilenameMatches(tempDir, "pig/d");
        assertTrue(matchesSecond.contains("pig/dog/"));
        assertEquals(1, matchesSecond.size());
    }
}
