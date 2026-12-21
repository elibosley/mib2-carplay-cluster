package cpnav;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.file.Files;

/**
 * The other half of libcpnav/test/drive.txt: the route objects libcpnav.so wrote in the unit's
 * iAP2 driver (realdrv drive), one after the other, through the cluster jar.
 *
 * Arguments: drive.txt, and the folder with the objects.
 */
public final class DriveCheck {
    public static void main(String[] args) throws Exception {
        ClusterCheck.setUp();
        ClusterCheck.laneSetting(true);
        BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(args[0]), "UTF-8"));
        int message = 0;
        int lineNumber = 0;
        int expected = 0;
        for (String line = in.readLine(); line != null; line = in.readLine()) {
            lineNumber++;
            if (line.startsWith("turn ") || line.startsWith("route ") || line.startsWith("lanes ")) {
                ClusterCheck.object(Files.readAllBytes(new File(args[1], String.valueOf(++message)).toPath()));
                ClusterCheck.tick();
            } else if (line.equals("unplug")) {
                ClusterCheck.object(Files.readAllBytes(new File(args[1], "0").toPath()));
                ClusterCheck.tick();
            } else if (line.startsWith("wait ")) {
                for (int i = 0; i < 2 * Integer.parseInt(line.substring(5)); i++) {
                    ClusterCheck.tick();
                }
            } else if (line.startsWith("expect lanes ")) {
                expected++;
                ClusterCheck.ack();
                ClusterCheck.eq(line.substring(13), ClusterCheck.laneList(), "drive.txt line " + lineNumber);
            } else if (line.startsWith("expect signs ")) {
                expected++;
                ClusterCheck.eq(line.substring(13), ClusterCheck.turnTo() + " | " + ClusterCheck.signPost() + " | then "
                        + ClusterCheck.arrow(2), "drive.txt line " + lineNumber);
            } else if (line.startsWith("expect ")) {
                expected++;
                ClusterCheck.eq(line.substring(7), !ClusterCheck.sentAny() ? "nothing sent" : ClusterCheck.guidance()
                        + " | " + ClusterCheck.arrow() + " | " + ClusterCheck.next() + " | " + ClusterCheck.left(),
                        "drive.txt line " + lineNumber);
            } else if (line.length() != 0 && line.charAt(0) != '#') {
                throw new IllegalArgumentException("drive.txt line " + lineNumber + ": " + line);
            }
        }
        in.close();
        ClusterCheck.check(expected >= 20 && new File(args[1]).list().length == message + 1,
                "the objects are not of this drive: " + message + " messages, " + new File(args[1]).list().length + " objects");
        ClusterCheck.finish("drive");
    }
}
