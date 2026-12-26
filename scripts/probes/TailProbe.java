import java.nio.file.*; import java.util.*;
/** Two ways to end a quoted word with a backslash, through this JDK and cmd.exe. */
public class TailProbe {
    static String old(String a){return "\""+a.substring(0,a.length()-1)+"\\\\\"";}
    static String fresh(String a){return "\""+a.substring(0,a.length()-1)+"\"\\\\\"\"";}
    public static void main(String[] x) throws Exception {
        Path d=Files.createTempDirectory("tail");
        Files.writeString(d.resolve("show.js"),"for (const a of process.argv.slice(2)) console.log('['+a+']');\n");
        Files.writeString(d.resolve("show.cmd"),"@ECHO off\r\nSETLOCAL\r\nnode  \"%~dp0show.js\" %*\r\n");
        for (String mode : new String[]{"unset","true","false"}) {
            if (mode.equals("unset")) System.clearProperty("jdk.lang.Process.allowAmbiguousCommands"); else System.setProperty("jdk.lang.Process.allowAmbiguousCommands",mode);
            for (String a : List.of("C:\\R & D\\","a &echo>canary& \\","R&D\\")) for (boolean o : new boolean[]{true,false}) {
                String said; try { Process p=new ProcessBuilder(d.resolve("show.cmd").toString(),o?old(a):fresh(a),"last").directory(d.toFile()).redirectErrorStream(true).start();
                    said=new String(p.getInputStream().readAllBytes()).strip().replaceAll("\\R"," / "); p.waitFor(); } catch (Exception e) { said=e.toString(); }
                boolean ran=Files.deleteIfExists(d.resolve("canary"));
                System.out.println("PROBE java="+Runtime.version().feature()+" ambiguous="+mode+" form="+(o?"old":"new")+" arg="+a+" -> "+(said.equals("["+a+"] / [last]")?"OK":"WRONG "+said)+(ran?" CANARY RAN":""));
            }}}}
