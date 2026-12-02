package org.firstinspires.ftc.teamcode.auto.paths;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.api.PoseFactory;
import com.pedropathing.math.Pose;

/**
 * Calibrated Red-alliance reference poses and autonomous timing/shooting constants.
 * Blue-alliance poses are derived by mirroring across {@link org.firstinspires.ftc.teamcode.config.FieldGeometry#SYMMETRY_CENTER_IN}.
 */
@Configurable
public class AutoPoses {
    public static PoseFactory factory = PoseFactory.degrees();

    // Hive Up (Red reference poses, inches & degrees)
    public static Pose hiveUpStart = factory.of(59.5, 8.0, 270.0);
    public static Pose hiveUpIntermediate = factory.of(30.0, 30.0, 270.0);
    public static Pose hiveUpEnd = factory.of(12.0, 90.0, 270.0);

    // Hive Down (Red reference poses, inches & degrees)
    public static Pose hiveDownStart = factory.of(59.5, 133.5, 90.0);
    public static Pose hiveDownIntermediate = factory.of(59.5, 120.0, 90.0);
    public static Pose hiveDownEnd = factory.of(12.0, 120.0, 90.0);

    // Launch advance & autonomous timing windows
    public static double launchAdvanceInches = 2.0;
    public static double hiveUpShootWindowMs = 6000.0;
    public static double hiveDownDelayMs = 7000.0;
    public static double hiveDownShootWindowMs = 4500.0;

    // Shooting mode & fallback parameters
    public static boolean useCalculatedAutoShot = true;
    public static double fallbackAutoRpm = 2700.0;
    public static double fallbackAutoHood = 0.44;
}
