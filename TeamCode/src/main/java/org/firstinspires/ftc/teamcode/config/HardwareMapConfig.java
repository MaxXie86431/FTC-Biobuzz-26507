package org.firstinspires.ftc.teamcode.config;

/**
 * Hardware port assignments, encoder geometry, battery voltage bounds,
 * and calibrated drivetrain kinematics for Team 26507 BioBuzz.
 */
public final class HardwareMapConfig {
    private HardwareMapConfig() {}

    // Drivetrain motor ports
    public static final int FRONT_LEFT_PORT = 1;           // Control Hub, FORWARD
    public static final int FRONT_RIGHT_PORT = 0;          // Expansion Hub, REVERSE
    public static final int BACK_LEFT_PORT = 0;            // Control Hub, FORWARD
    public static final int BACK_RIGHT_PORT = 2;           // Expansion Hub, FORWARD

    // Mechanism motor ports
    public static final int INTERMEDIATE_PORT = 2;         // Control Hub
    public static final int INTAKE_PORT = 3;               // Control Hub
    public static final int FLYWHEEL_PRIMARY_PORT = 1;     // Expansion Hub, REVERSE
    public static final int FLYWHEEL_SECONDARY_PORT = 3;   // Expansion Hub, REVERSE

    // Servo ports
    public static final int HOOD_SERVO_PORT = 4;           // Control Hub
    public static final int BLOCKER_SERVO_PORT = 1;        // Expansion Hub, REVERSE

    // Flywheel encoder constants (6000 RPM / 28 CPR bare motors)
    public static final double FLYWHEEL_TICKS_PER_REV = 28.0;
    public static final double FLYWHEEL_DEGREES_PER_TICK = 360.0 / 28.0;

    // Voltage safety & compensation constants
    public static final double NOMINAL_VOLTAGE = 12.0;
    public static final double MIN_SAFE_VOLTAGE = 8.0;
    public static final double MAX_SAFE_VOLTAGE = 15.0;

    // Calibrated Pedro Foresight drivetrain kinematics (in/s)
    public static final double CALIBRATED_MAX_FORWARD_IPS = 66.15643578453103;
    public static final double CALIBRATED_MAX_STRAFE_IPS = 55.03019937348296;
    public static final double CALIBRATED_STRAFE_COMPENSATION =
            CALIBRATED_MAX_FORWARD_IPS / CALIBRATED_MAX_STRAFE_IPS;
}
