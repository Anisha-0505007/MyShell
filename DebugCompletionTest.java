import java.io.File;
import java.util.Set;

public class DebugCompletionTest {
    public static void main(String[] args) throws Exception {
        Set<String> matches = new java.util.TreeSet<>();
        matches.add("xyz_cow");
        matches.add("xyz_cow_bee");
        matches.add("xyz_cow_bee_owl");
        System.out.println("LCP=" + Main.getLongestCommonPrefix(matches));

        File temp = new File(System.getProperty("java.io.tmpdir"), "codecrafters-shell-debug");
        temp.mkdirs();
        new File(temp, "xyz_cow").createNewFile();
        new File(temp, "xyz_cow_bee").createNewFile();
        new File(temp, "xyz_cow_bee_owl").createNewFile();
        System.out.println("Matches=" + Main.getFilenameMatches(temp, "xyz_") );
    }
}
