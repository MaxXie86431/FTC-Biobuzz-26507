package org.firstinspires.ftc.teamcode.config;

/**
 * Alliance selection for Team 26507 BioBuzz field geometry and OpMode routing.
 */
public enum Alliance {
    RED,
    BLUE;

    /**
     * Returns the alliance goal X coordinate in inches, reading live-tunable values
     * from {@link FieldGeometry}.
     */
    public double goalX() {
        return this == RED ? FieldGeometry.RED_GOAL_X : FieldGeometry.BLUE_GOAL_X;
    }

    public boolean isRed() {
        return this == RED;
    }

    public boolean isBlue() {
        return this == BLUE;
    }

    /**
     * Returns the registered Driver Station TeleOp name for this alliance.
     */
    public String teleOpName() {
        return this == RED ? "Red TeleOp" : "Blue TeleOp";
    }
}
