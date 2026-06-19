public class TestArg {
    public static void main(String[] args) {
        System.out.println("Arg count: " + args.length);
        for(int i=0; i<args.length; i++) {
            System.out.println("Arg " + i + ": [" + args[i] + "]");
        }
    }
}
