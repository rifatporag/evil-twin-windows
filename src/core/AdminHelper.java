package core;

import java.io.File;
import javax.swing.*;

public class AdminHelper {

    public static boolean isAdminProcess() {
        try {
            ProcessBuilder pb = new ProcessBuilder("net", "session");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            p.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
            return p.waitFor() == 0;
        } catch (Exception e) { return false; }
    }

    /** Relaunches the app elevated via UAC. Works for both the packaged exe and `java -jar`. */
    public static boolean requestElevationAndExit() {
        try {
            String exePath = System.getProperty("jpackage.app-path");
            if (exePath != null) {
                new ProcessBuilder("powershell", "-Command",
                    "Start-Process -FilePath '" + exePath.replace("'", "''") + "' -Verb RunAs").start();
                System.exit(0);
                return true;
            }
            String jar = jarPath();
            if (jar != null) {
                String javaw = System.getProperty("java.home") + File.separator + "bin" + File.separator + "javaw.exe";
                new ProcessBuilder("powershell", "-Command",
                    "Start-Process -FilePath '" + javaw.replace("'", "''")
                    + "' -ArgumentList '-jar','\"" + jar.replace("'", "''")
                    + "\"' -Verb RunAs").start();
                System.exit(0);
                return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private static String jarPath() {
        try {
            File f = new File(AdminHelper.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
            return f.isFile() && f.getName().endsWith(".jar") ? f.getAbsolutePath() : null;
        } catch (Exception e) { return null; }
    }

    public static boolean showElevationDialogAndRelaunch() {
        int choice = JOptionPane.showOptionDialog(null,
            "Evil Twin Shield needs administrator privileges\n" +
            "to control the Windows Firewall.\n\n" +
            "Click 'Run as Admin' to restart with full protection.\n" +
            "Click 'Continue' to run without firewall control.",
            "Administrator Required",
            JOptionPane.YES_NO_OPTION,
            JOptionPane.WARNING_MESSAGE, null,
            new String[]{"Run as Admin", "Continue Anyway"},
            "Run as Admin");
        return choice == JOptionPane.YES_OPTION && requestElevationAndExit();
    }
}
