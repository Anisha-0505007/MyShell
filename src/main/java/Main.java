import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        Scanner scanner = new Scanner(System.in);
        File currentDirectory = new File(System.getProperty("user.dir"));

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();
            if (input.equals("exit")) {
                break;
            }

            if (input.equals("echo")) {
                System.out.println("");
            } else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            } else if (input.equals("pwd")) {
                System.out.println(currentDirectory.getAbsolutePath());
            } else if (input.equals("cd ~")) {
                String home = System.getenv("HOME");
                File targetDir = home == null ? null : new File(home);
                if (targetDir != null && targetDir.exists() && targetDir.isDirectory()) {
                    currentDirectory = targetDir.getCanonicalFile();
                } else {
                    System.out.println("cd: ~: No such file or directory");
                }
            } else if (input.startsWith("cd ") && input.length() > 3) {
                String target = input.substring(3);
                File targetDir = target.startsWith("/") ? new File(target) : new File(currentDirectory, target);
                if (targetDir.exists() && targetDir.isDirectory()) {
                    currentDirectory = targetDir.getCanonicalFile();
                } else {
                    System.out.println("cd: " + target + ": No such file or directory");
                }
            } else if (input.equals("type exit") || input.equals("type echo") || input.equals("type pwd") || input.equals("type cd") || input.equals("type type")) {
                System.out.println(input.substring(5) + " is a shell builtin");
            } else if (input.startsWith("type ")) {
                String cmd = input.substring(5);
                File executable = findExecutable(cmd);
                if (executable != null) {
                    System.out.println(cmd + " is " + executable.getPath());
                } else {
                    System.out.println(cmd + ": not found");
                }
            } else {
                String[] parts = input.split(" ");
                File executable = findExecutable(parts[0]);
                if (executable != null) {
                    List<String> command = new ArrayList<>();
                    for (String part : parts) {
                        command.add(part);
                    }
                    ProcessBuilder builder = new ProcessBuilder(command);
                    builder.directory(currentDirectory);
                    builder.inheritIO();
                    Process process = builder.start();
                    process.waitFor();
                } else {
                    System.out.println(input + ": command not found");
                }
            }
        }
    }

    private static File findExecutable(String cmd) {
        String path = System.getenv("PATH");
        if (path == null) {
            return null;
        }

        for (String dir : path.split(File.pathSeparator, -1)) {
            File file = dir.isEmpty() ? new File(cmd) : new File(dir, cmd);
            if (file.exists() && file.isFile() && file.canExecute()) {
                return file;
            }
        }
        return null;
    }
}
