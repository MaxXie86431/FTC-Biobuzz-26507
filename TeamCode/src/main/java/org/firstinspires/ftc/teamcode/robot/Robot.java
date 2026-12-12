package org.firstinspires.ftc.teamcode.robot;

import androidx.annotation.NonNull;
import java.util.Set;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.follower.Follower;
import com.pedropathing.ivy.Command;

import static com.pedropathing.ivy.commands.Commands.waitMs;
import static com.pedropathing.ivy.commands.Commands.onInterrupt;
import static com.pedropathing.ivy.groups.Groups.parallel;
import static com.pedropathing.ivy.groups.Groups.sequential;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.robot.Mechanism;
import dev.nextftc.robot.NextRobot;

import org.firstinspires.ftc.teamcode.mechanisms.Drivetrain;
import org.firstinspires.ftc.teamcode.mechanisms.Flywheel;
import org.firstinspires.ftc.teamcode.mechanisms.Intake;
import org.firstinspires.ftc.teamcode.mechanisms.Intermediate;
import org.firstinspires.ftc.teamcode.mechanisms.Blocker;
import org.firstinspires.ftc.teamcode.pedro.Constants;

@Configurable
public class Robot implements NextRobot {
    private  Follower follower;

    private final Drivetrain drivetrain = new Drivetrain();
    private final Intake intake = new Intake();
    private final Intermediate intermediate = new Intermediate();
    private final Flywheel flywheel = new Flywheel();
    private final Blocker blocker = new Blocker();
    public static int teleCharge = 1000;
    public static int autoCharge = 2000;
    public static double servoWait = 500;
    public static double reverseTime = 300;
    public Robot() {}
    // ==================== Follower ====================
    public void createFollower() {
        follower = Constants.create(RobotController.hardwareMap());
    }

    public Follower getFollower() {
        return follower;
    }

    // ==================== Getters ====================
    public Drivetrain getDrivetrain() {
        return drivetrain;
    }

    public Intake getIntake() {
        return intake;
    }

    public Intermediate getIntermediate() {
        return intermediate;
    }

    public Blocker getBlocker() {
        return blocker;
    }

    public Flywheel getFlywheel(){ return flywheel; }

    // ==================== Multi-Mechanism Actions ====================
    public Command intake() {
        return parallel(intake.inward(), intermediate.inward());
    }

    public Command outTake() {
        return parallel(intake.outward(), intermediate.outward());
    }

    public Command legacyManualShot() {
        return shoot(flywheel.rollOut());
    }

    public Command manualShot(int charge) {
        return shoot(flywheel.setRPM(Flywheel::getManualTargetRPM));
    }

    public Command manualShotCopy(int charge) {
        return manualShot(charge);
    }

    public Command cornerShot() {
        return shoot(flywheel.setRPM(() -> Flywheel.cornerRPM + Flywheel.padding));
    }

    private Command shoot(Command spinFlywheel) {
        return parallel(
                spinFlywheel,
                sequential(
                        parallel(
                                waitMs(teleCharge),
                                intermediate.outward().raceWith(waitMs(reverseTime))
                        ),
                        blocker.open(),
                        waitMs(servoWait),
                        parallel(intake.inward(), intermediate.inward())
                )
        ).with(onInterrupt(() -> blocker.close().start()));
    }

    public Command eject() {
        return sequential(
                blocker.open(),
                waitMs(servoWait),
                parallel(flywheel.rollIn(), intermediate.outward())
        ).with(onInterrupt(() -> blocker.close().start()));
    }

    // ==================== Initialization ====================
    public Command init() {
        return blocker.close();
    }

    // ==================== Returning Mechanisms ====================
    @NonNull
    @Override
    public Set<Mechanism> getMechanisms() {
        return Set.of(drivetrain, intake, intermediate, flywheel, blocker);
    }
}
