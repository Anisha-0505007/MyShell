import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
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
        File tempDir = createTempDir();
        File fileA = new File(tempDir, "readme.txt");
        File fileB = new File(tempDir, "report.log");
        File fileC = new File(tempDir, "other.txt");
        fileA.createNewFile();
        fileB.createNewFile();
        fileC.createNewFile();

        Set<String> matches = Main.getFilenameMatches(tempDir, "re");
        assertTrue(matches.contains("readme.txt"));
        assertTrue(matches.contains("report.log"));
        assertFalse(matches.contains("other.txt"));
        assertEquals(2, matches.size());
    }

    @Test
    public void testGetFilenameMatches_nestedPath() throws Exception {
        File tempDir = createTempDir();
        File nestedDir = new File(tempDir, "path/to");
        nestedDir.mkdirs();

        File nestedFile = new File(nestedDir, "file.txt");
        nestedFile.createNewFile();

        Set<String> matches = Main.getFilenameMatches(tempDir, "path/to/f");
        assertEquals(1, matches.size());
        assertTrue(matches.contains("path/to/file.txt"));
    }

    @Test
    public void testGetFilenameMatches_directoryCompletion() throws Exception {
        File tempDir = createTempDir();
        File nestedDir = new File(tempDir, "pig/dog");
        nestedDir.mkdirs();

        Set<String> matchesFirst = Main.getFilenameMatches(tempDir, "p");
        assertTrue(matchesFirst.contains("pig/"));
        assertEquals(1, matchesFirst.size());

        Set<String> matchesSecond = Main.getFilenameMatches(tempDir, "pig/d");
        assertTrue(matchesSecond.contains("pig/dog/"));
        assertEquals(1, matchesSecond.size());
    }

    @Test
    public void testGetFilenameMatches_noMatch() throws Exception {
        File tempDir = createTempDir();
        File nestedDir = new File(tempDir, "apple/strawberry");
        nestedDir.mkdirs();

        Set<String> matches = Main.getFilenameMatches(tempDir, "apple/strawberry/absent_filenam");
        assertTrue(matches.isEmpty());
    }

    @Test
    public void testGetFilenameMatches_multipleMatches() throws Exception {
        File tempDir = createTempDir();
        File fileA = new File(tempDir, "bar.txt");
        File dirB = new File(tempDir, "foo");
        dirB.mkdirs();
        fileA.createNewFile();

        Set<String> matches = Main.getFilenameMatches(tempDir, "");
        assertTrue(matches.contains("bar.txt"));
        assertTrue(matches.contains("foo/"));
        assertEquals(2, matches.size());
    }

    private File createTempDir() throws IOException {
        File tempDir = File.createTempFile("codecrafters-shell-test-dir", "");
        tempDir.delete();
        tempDir.mkdirs();
        tempDir.deleteOnExit();
        return tempDir;
    }
}
