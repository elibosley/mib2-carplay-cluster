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
 * adds one call to each, so that cpnav.Arrival sees every status before it is sent; and sends
 * the four NavigationService calls of LaneGuidance.computeFullLaneGuidanceList to cpnav.Lanes;
 * and passes the HMI's start-up list through cpnav.FastStart.
 * Done here rather than with changed sources, so that no VW code is kept in this repository.
 *
 *   java ArrivalHook <lsd.jar> <classes dir>
 */
public final class ArrivalHook {
    private static final String FUNCTIONS = "de/vw/mib/bap/mqbab2/navsd/functions/";
    private static final String STATUS = "de/vw/mib/bap/mqbab2/generated/navsd/serializer/";

    public static void main(String[] args) throws Exception {
        hook(args[0], args[1], "DistanceToDestination", "distance");
        hook(args[0], args[1], "TimeToDestination", "time");
        lanes(args[0], args[1]);
        startOrder(args[0], args[1]);
    }

    private static final String NAV = "de/vw/mib/bap/mqbab2/common/api/navigation/NavigationService";

    /**
     * In LaneGuidance.computeFullLaneGuidanceList: getLaneGuidance() (twice), getRouteGuidanceState()
     * and isSetupLaneGuidanceActive() on the NavigationService become Lanes.lanes, routeState and
     * visible with that service as their argument.
     */
    private static void lanes(String jar, String dir) throws Exception {
        final String[] from = {"getLaneGuidance", "getRouteGuidanceState", "isSetupLaneGuidanceActive"};
        final String[] desc = {"()Ljava/util/Iterator;", "()I", "()Z"};
        final String[] to = {"lanes", "routeState", "visible"};
        final int[] want = {2, 1, 1};
        final int[] found = new int[3];
        final String name = "LaneGuidance";
        ClassReader in = new ClassReader(entry(jar, FUNCTIONS + name + ".class"));
        ClassWriter out = new ClassWriter(in, ClassWriter.COMPUTE_MAXS);
        in.accept(new ClassVisitor(Opcodes.ASM5, out) {
            public MethodVisitor visitMethod(int access, String n, String d, String sig, String[] ex) {
                MethodVisitor v = super.visitMethod(access, n, d, sig, ex);
                if (!n.equals("computeFullLaneGuidanceList")) {
                    return v;
                }
                return new MethodVisitor(Opcodes.ASM5, v) {
                    public void visitMethodInsn(int op, String owner, String m, String md, boolean itf) {
                        for (int i = 0; i < from.length; i++) {
                            if (op == Opcodes.INVOKEINTERFACE && owner.equals(NAV) && m.equals(from[i]) && md.equals(desc[i])) {
                                found[i]++;
                                super.visitMethodInsn(Opcodes.INVOKESTATIC, "cpnav/Lanes", to[i],
                                        "(L" + NAV + ";" + md.substring(1), false);
                                return;
                            }
                        }
                        super.visitMethodInsn(op, owner, m, md, itf);
                    }
                };
            }
        }, 0);
        for (int i = 0; i < from.length; i++) {
            if (found[i] != want[i]) {
                throw new Exception(name + ": " + from[i] + " called " + found[i] + " times, expected " + want[i]);
            }
        }
        File f = new File(dir, FUNCTIONS + name + ".class");
        f.getParentFile().mkdirs();
        FileOutputStream w = new FileOutputStream(f);
        w.write(out.toByteArray());
        w.close();
        System.out.println(name + ": lanes, route state and setting through cpnav.Lanes");
    }

    /** StartupVariantDefinitionBuilder.buildStartupDefinitionFromStream returns FastStart.order(its list). */
    private static void startOrder(String jar, String dir) throws Exception {
        final String path = "de/vw/mib/asl/framework/internal/startupv7r/StartupVariantDefinitionBuilder";
        final String units = "[Lde/vw/mib/asl/framework/internal/startupv7r/model/AbstractWorkUnit;";
        final int[] added = new int[1];
        ClassReader in = new ClassReader(entry(jar, path + ".class"));
        ClassWriter out = new ClassWriter(in, ClassWriter.COMPUTE_MAXS);
        in.accept(new ClassVisitor(Opcodes.ASM5, out) {
            public MethodVisitor visitMethod(int access, String n, String desc, String sig, String[] ex) {
                MethodVisitor v = super.visitMethod(access, n, desc, sig, ex);
                if (!n.equals("buildStartupDefinitionFromStream") || !desc.equals("([I)" + units)) {
                    return v;
                }
                return new MethodVisitor(Opcodes.ASM5, v) {
                    public void visitInsn(int op) {
                        if (op == Opcodes.ARETURN) {
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "cpnav/FastStart", "order", "(" + units + ")" + units, false);
                            added[0]++;
                        }
                        super.visitInsn(op);
                    }
                };
            }
        }, 0);
        if (added[0] != 1) {
            throw new Exception("start-up list: " + added[0] + " places for the call, expected 1");
        }
        File f = new File(dir, path + ".class");
        f.getParentFile().mkdirs();
        FileOutputStream w = new FileOutputStream(f);
        w.write(out.toByteArray());
        w.close();
        System.out.println("start-up list: through cpnav.FastStart");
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
