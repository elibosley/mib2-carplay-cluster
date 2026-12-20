import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

/**
 * Build step: takes the unit's DistanceToDestination and TimeToDestination out of lsd.jar and
 * adds one call to each, so that cpnav.Arrival sees every status before it is sent. Done here
 * rather than with changed sources, so that no VW code is kept in this repository.
 *
 *   java ArrivalHook <lsd.jar> <classes dir>
 */
public final class ArrivalHook {
    private static final String FUNCTIONS = "de/vw/mib/bap/mqbab2/navsd/functions/";
    private static final String STATUS = "de/vw/mib/bap/mqbab2/generated/navsd/serializer/";

    public static void main(String[] args) throws Exception {
        hook(args[0], args[1], "DistanceToDestination", "distance");
        hook(args[0], args[1], "TimeToDestination", "time");
    }

    /** In compute<name>Status(), just before it returns the status: Arrival.<call>(status). */
    private static void hook(String jar, String dir, String name, final String call) throws Exception {
        final String status = "L" + STATUS + name + "_Status;";
        final String method = "compute" + name + "Status";
        final int[] added = new int[1];
        ClassReader in = new ClassReader(entry(jar, FUNCTIONS + name + ".class"));
        ClassWriter out = new ClassWriter(in, ClassWriter.COMPUTE_MAXS);
        in.accept(new ClassVisitor(Opcodes.ASM5, out) {
            public MethodVisitor visitMethod(int access, String n, String desc, String sig, String[] ex) {
                MethodVisitor v = super.visitMethod(access, n, desc, sig, ex);
                if (!n.equals(method) || !desc.equals("()" + status)) {
                    return v;
                }
                return new MethodVisitor(Opcodes.ASM5, v) {
                    public void visitInsn(int op) {
                        if (op == Opcodes.ARETURN) {
                            super.visitInsn(Opcodes.DUP);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "cpnav/Arrival", call, "(" + status + ")V", false);
                            added[0]++;
                        }
                        super.visitInsn(op);
                    }
                };
            }
        }, 0);
        if (added[0] != 1) {
            throw new Exception(name + ": " + added[0] + " places for the call, expected 1");
        }
        File f = new File(dir, FUNCTIONS + name + ".class");
        f.getParentFile().mkdirs();
        FileOutputStream w = new FileOutputStream(f);
        w.write(out.toByteArray());
        w.close();
        System.out.println(name + ": Arrival." + call + " added");
    }

    private static byte[] entry(String jar, String path) throws Exception {
        JarFile j = new JarFile(jar);
        ZipEntry e = j.getEntry(path);
        if (e == null) {
            throw new Exception(path + " is not in " + jar);
        }
        byte[] b = new byte[(int) e.getSize()];
        new DataInputStream(j.getInputStream(e)).readFully(b);
        j.close();
        return b;
    }
}
