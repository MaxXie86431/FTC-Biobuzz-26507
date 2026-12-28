package org.firstinspires.ftc.teamcode.mechanisms;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.ivy.Command;

import dev.nextftc.robot.Mechanism;
import dev.nextftc.hardware.actuators.NextMotor;
import dev.nextftc.hardware.RobotController;

@Configurable
public class Intake implements Mechanism {

    private final NextMotor intakeLeft = new NextMotor(RobotController.expansionHub(), 0);
    private final NextMotor intakeRight = new NextMotor(RobotController.expansionHub(), 3);
    public static double intakeValue = -1.0;
    public static double outtakeValue = 0.3;

    private void setThrottle(double throttle) {
        intakeLeft.setThrottle(throttle);
        intakeRight.setThrottle(-throttle);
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

}