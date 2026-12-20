package cpnav;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;

/**
 * Build-time check of TurnMap's numbers against org.dsi.ifc.androidauto2.Constants.
 *
 * The cluster jar carries the fork's own Constants, and -Xbootclasspath/p puts it in
 * front of the unit's, so that copy is what NavTurn reads at runtime: TurnMap must
 * equal it (exit code 1 otherwise). The unit's own class (lsd.jar) is printed next to
 * it wherever it differs, for the reviewed baseline (cluster/expected-checks.txt).
 *
 * The fork's copy is a decompiled interface in which most numbers are 0 (interface
 * fields are compile-time constants, so javac copies that 0 into every class that
 * names one). Stock classes carry their own copies and are unaffected; a fork or
 * cpnav source that names one of those fields would get 0 instead of the unit's
 * number. Every source under the given directories is searched for such a name
 * (exit code 1 if one is found).
 *
 *   java -cp <TurnMap classes> cpnav.ConstantsCheck <lsd.jar> <cluster jar> <source dir>...
 */
public final class ConstantsCheck {
    private static final String NAME = "org.dsi.ifc.androidauto2.Constants";

    public static void main(String[] args) throws Exception {
        Class unit = load(args[0]);
        Class jar = load(args[1]);
        int checked = 0;
        int bad = 0;
        StringBuffer unitDiffers = new StringBuffer();
        Field[] fields = TurnMap.class.getDeclaredFields();
        for (int i = 0; i < fields.length; i++) {
            Field f = fields[i];
            String name = f.getName();
            String theirs;
            if (name.startsWith("SIDE_")) {
                theirs = "NAVIGATIONTURNSIDE_" + name.substring(5);
            } else if (name.startsWith("EV_")) {
                theirs = "NAVIGATIONTURNEVENT_" + name.substring(3);
            } else {
                continue;
            }
            if (!Modifier.isStatic(f.getModifiers()) || f.getType() != int.class) {
                continue;
            }
            checked++;
            int ours = f.getInt(null);
            Integer inJar = value(jar, theirs);
            Integer inUnit = value(unit, theirs);
            if (inJar == null || inJar.intValue() != ours) {
                System.out.println("DIFFERENT: TurnMap." + name + " = " + ours + ", the jar's " + theirs + " = " + inJar);
                bad++;
            }
            if (inUnit == null || inJar == null || inUnit.intValue() != inJar.intValue()) {
                unitDiffers.append("  the unit's lsd.jar differs: " + theirs + " = " + inUnit + " (jar " + inJar
                        + "; NavTurn reads the jar's)\n");
            }
        }
        System.out.println("TurnMap against the jar's Constants: " + checked + " numbers, " + bad + " different");
        System.out.print(unitDiffers);

        // every int field where the jar's copy and the unit's differ, and who names one
        Field[] all = unit.getFields();
        java.util.List differ = new java.util.ArrayList();
        int ints = 0;
        for (int i = 0; i < all.length; i++) {
            if (all[i].getType() != int.class) {
                continue;
            }
            ints++;
            Integer inJar = value(jar, all[i].getName());
            if (inJar == null || inJar.intValue() != all[i].getInt(null)) {
                differ.add(all[i].getName());
            }
        }
        System.out.println("the jar's Constants differs from the unit's in " + differ.size() + " of " + ints + " int fields");
        int uses = 0;
        for (int a = 2; a < args.length; a++) {
            uses += scan(new File(args[a]), new File(args[a]), differ);
        }
        System.out.println("sources naming one of them: " + (uses == 0 ? "none" : String.valueOf(uses)));
        System.exit(bad == 0 && checked >= 16 && uses == 0 ? 0 : 1);
    }

    /** Prints and counts lines that name Constants.<one of names> or implement Constants. */
    private static int scan(File root, File f, java.util.List names) throws Exception {
        if (f.isDirectory()) {
            File[] kids = f.listFiles();
            java.util.Arrays.sort(kids);
            int n = 0;
            for (int i = 0; i < kids.length; i++) {
                n += scan(root, kids[i], names);
            }
            return n;
        }
        if (!f.getName().endsWith(".java") || f.getPath().endsWith("org/dsi/ifc/androidauto2/Constants.java")) {
            return 0;
        }
        String rel = f.getPath().substring(root.getPath().length());
        int n = 0;
        BufferedReader r = new BufferedReader(new FileReader(f));
        try {
            String line;
            int no = 0;
            while ((line = r.readLine()) != null) {
                no++;
                boolean hit = line.indexOf("androidauto2.Constants") >= 0 && line.indexOf("implements") >= 0;
                for (int i = 0; i < names.size() && !hit; i++) {
                    String want = "Constants." + names.get(i);
                    int at = line.indexOf(want);
                    while (at >= 0 && !hit) {
                        int end = at + want.length();
                        hit = end == line.length() || !Character.isJavaIdentifierPart(line.charAt(end));
                        at = line.indexOf(want, at + 1);
                    }
                }
                if (hit) {
                    System.out.println("  names a field the jar has wrong: " + rel + ":" + no + ": " + line.trim());
                    n++;
                }
            }
        } finally {
            r.close();
        }
        return n;
    }

    private static Class load(String jarPath) throws Exception {
        URLClassLoader l = new URLClassLoader(new URL[] { new File(jarPath).toURI().toURL() }, null);
        return Class.forName(NAME, true, l);
    }

    private static Integer value(Class c, String field) {
        try {
            return Integer.valueOf(c.getField(field).getInt(null));
        } catch (Exception e) {
            return null;
        }
    }
}
