package org.firstinspires.ftc.teamcode.mechanisms;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;

import dev.nextftc.robot.Mechanism;
import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.hardware.RobotController;

@Configurable
public class Intake implements Mechanism {

    private final NextMotor backRight = new NextMotor(RobotController.expansionHub(), 0);
    private final NextMotor backLeft = new NextMotor(RobotController.expansionHub(), 1);
    public static double intakeValue = 0.6;
    public static double outtakeValue = -0.3;

    public Intake() {
        backLeft.setDirection(NextMotor.Direction.REVERSE);
    }

    public Command inward() {
        return Command.build()
                .requiring(this)
                .setStart(() -> setThrottle(intakeValue))
                .setEnd(condition -> setThrottle(0.0));
    }

    public Command outward() {
        return Command.build()
                .requiring(this)
                .setStart(() -> setThrottle(outtakeValue))
                .setEnd(condition -> setThrottle(0.0));
    }

    private void setThrottle(double throttle) {
        backRight.setThrottle(throttle);
        backLeft.setThrottle(throttle);
    }
}
