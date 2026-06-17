import java.io.File;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
        Scanner scanner = new Scanner(System.in);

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
            } else if (input.equals("type exit") || input.equals("type echo") || input.equals("type type")) {
                System.out.println(input.substring(5) + " is a shell builtin");
            } else if (input.startsWith("type ")) {
                String cmd = input.substring(5);
                String path = System.getenv("PATH");
                boolean found = false;
                if (path != null) {
                    for (String dir : path.split(File.pathSeparator, -1)) {
                        File file = dir.isEmpty() ? new File(cmd) : new File(dir, cmd);
                        if (file.exists() && file.isFile() && file.canExecute()) {
                            System.out.println(cmd + " is " + file.getPath());
                            found = true;
                            break;
                        }
                    }
                }
                if (!found) {
                    System.out.println(cmd + ": not found");
                }
            } else {
                System.out.println(input + ": command not found");
            }
        }
    }
}
