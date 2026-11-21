package org.firstinspires.ftc.teamcode.robot;

import androidx.annotation.NonNull;
import java.util.Set;
import java.util.function.DoubleSupplier;

import com.bylazar.configurables.annotations.Configurable;
import com.pedropathing.follower.Follower;
import com.pedropathing.ivy.Command;

import static com.pedropathing.ivy.commands.Commands.waitMs;
import static com.pedropathing.ivy.commands.Commands.onInterrupt;
import static com.pedropathing.ivy.groups.Groups.parallel;
import static com.pedropathing.ivy.groups.Groups.sequential;
import static com.pedropathing.ivy.groups.Groups.loop;
import static com.pedropathing.ivy.commands.Commands.lazy;

import dev.nextftc.hardware.RobotController;
import dev.nextftc.robot.Mechanism;
import dev.nextftc.robot.NextRobot;

import org.firstinspires.ftc.teamcode.mechanisms.Drivetrain;
import org.firstinspires.ftc.teamcode.mechanisms.Flywheel;
import org.firstinspires.ftc.teamcode.mechanisms.Hood;
import org.firstinspires.ftc.teamcode.mechanisms.Intake;
import org.firstinspires.ftc.teamcode.mechanisms.Intermediate;
import org.firstinspires.ftc.teamcode.mechanisms.Blocker;
import org.firstinspires.ftc.teamcode.pedro.Constants;

@Configurable
public class Robot implements NextRobot {
    private  Follower follower;

    private final Drivetrain drivetrain = new Drivetrain();
    private final Intermediate intermediate = new Intermediate();
    private final Intake intake = new Intake();
    private final Flywheel flywheel = new Flywheel();
    private final Blocker blocker = new Blocker();
    private final Hood hood = new Hood();
    public static int teleCharge = 1000;
    public static int autoCharge = 2000;
    public static double servoWait = 500;
    public static double reverseTime = 300;
    public static double[] hoodDistances = {30.3, 33.9, 35.9, 39.9, 42.8, 44.7, 47.3, 50.3, 54.9};
    public static double[] hoodPositions  = {0.06, 0.1, 0.14, 0.20, 0.26, 0.29, 0.48, 0.44, 0.5};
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

    public Hood getHood(){ return hood; }

    // ==================== Multi-Mechanism Actions ====================
    public Command intake() {
        return parallel(
                intake.inward(),
                intermediate.inward()
        );
    }

    public Command outTake() {
        return parallel(
                intake.outward(),
                intermediate.outward()
        );
    }

    public Command legacyManualShot() {
        return parallel(
                flywheel.rollOut(),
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

    public Command manualShot(int charge) {
        return parallel(
                loop(
                        lazy(() -> hood.setPosition(Hood.servoLaunchPosition)).requiring(hood)
                ),
                flywheel.setRPM(() -> Flywheel.manualRPM + Flywheel.padding),
                sequential(
                        parallel(
                                waitMs(Robot.teleCharge),
                                intermediate.outward().raceWith(waitMs(reverseTime))
                        ),
                        blocker.open(),
                        waitMs(servoWait),
                        parallel(intake.inward(), intermediate.inward())
                )
        ).with(onInterrupt(() -> blocker.close().start()));
    }

    public Command manualShotCopy(int charge) {
        return parallel(
                loop(
                        lazy(() -> hood.setPosition(Hood.servoLaunchPosition)).requiring(hood)
                ),
                flywheel.setRPM(() -> Flywheel.manualRPM + Flywheel.padding),
                sequential(
                        parallel(
                                waitMs(Robot.teleCharge),
                                intermediate.outward().raceWith(waitMs(reverseTime))
                        ),
                        blocker.open(),
                        waitMs(servoWait),
                        parallel(intake.inward(), intermediate.inward())
                )
        ).with(onInterrupt(() -> blocker.close().start()));
    }

    public Command cornerShot() {
        return parallel(
                loop(
                        lazy(() -> hood.setPosition(Hood.cornerLaunchPosition)).requiring(hood)
                ),
                flywheel.setRPM(() -> Flywheel.cornerRPM + Flywheel.padding),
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

    public Command calculatedShot(DoubleSupplier rpm, DoubleSupplier servolaunchPos) {
        return parallel(
                loop(
                        lazy(() -> hood.setPosition(servolaunchPos.getAsDouble())).requiring(hood)
                ),
                flywheel.setRPM(rpm),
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

    // ==================== Calculations ====================
    public static double interpolate(double[] xs, double[] ys, double x) {
        if (x <= xs[0]) return ys[0];
        if (x >= xs[xs.length - 1]) return ys[ys.length - 1];
        for (int i = 1; i < xs.length; i++) {
            if (x <= xs[i]) {
                double t = (x - xs[i - 1]) / (xs[i] - xs[i - 1]);
                return ys[i - 1] + t * (ys[i] - ys[i - 1]);
            }
        }
        return ys[ys.length - 1];
    }

    public double[] calculateLaunch(double distance) {
        double servoPos = Math.round(interpolate(hoodDistances, hoodPositions, distance) * 100.0) / 100.0;
        return new double[] {Flywheel.manualRPM, servoPos};
    }

    // ==================== Initialization ====================
    public Command init() {
        return parallel(
                hood.setPosition(Hood.servoLaunchPosition),
                blocker.close()
        );
    }

    // ==================== Returning Mechanisms ====================
    @NonNull
    @Override
    public Set<Mechanism> getMechanisms() {
        return Set.of(drivetrain, intermediate, intake, flywheel, blocker, hood);
    }
}