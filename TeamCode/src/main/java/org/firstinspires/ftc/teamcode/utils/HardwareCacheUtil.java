package org.firstinspires.ftc.teamcode.utils;

import com.qualcomm.robotcore.util.RobotLog;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import dev.nextftc.hardware.util.Caching;

/**
 * Utility for resetting NextFTC v2 {@link Caching} output delegates across OpMode restarts.
 *
 * <p>NextFTC v2 retains {@code NextRobot} and its hardware wrappers across OpModes. Resetting each
 * {@link Caching#cachedValue} field to {@link Double#NaN} guarantees the next commanded motor
 * power or servo position is written through to the SDK hardware controller.
 */
public final class HardwareCacheUtil {

    private static volatile Field cachedValueField;

    private HardwareCacheUtil() {
    }

    /**
     * Invalidates all {@link Caching} delegate fields declared on {@code device} and its
     * superclasses by setting each delegate's {@code cachedValue} to {@link Double#NaN}.
     *
     * <p>Never throws; logs a Driver Station global warning if reflection fails.
     *
     * @param device a NextFTC hardware wrapper (e.g. {@code NextMotor}, {@code NextServo},
     *               {@code NextCRServo}) or {@link Caching} delegate; {@code null} is a no-op
     */
    public static void invalidate(Object device) {
        if (device == null) {
            return;
        }

        try {
            if (device instanceof Caching) {
                resetCachingDelegate((Caching) device);
                return;
            }

            for (Class<?> cls = device.getClass(); cls != null && cls != Object.class; cls = cls.getSuperclass()) {
                Field[] fields = cls.getDeclaredFields();
                for (Field field : fields) {
                    if (Modifier.isStatic(field.getModifiers())) {
                        continue;
                    }
                    if (!Caching.class.isAssignableFrom(field.getType())) {
                        continue;
                    }
                    field.setAccessible(true);
                    Object delegate = field.get(device);
                    if (delegate instanceof Caching) {
                        resetCachingDelegate((Caching) delegate);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            String detail = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            RobotLog.addGlobalWarningMessage(
                    "HardwareCacheUtil: failed to invalidate cache on %s (%s)",
                    device.getClass().getSimpleName(),
                    detail
            );
        }
    }

    private static void resetCachingDelegate(Caching cache) throws ReflectiveOperationException {
        Field valueField = getCachedValueField();
        valueField.setDouble(cache, Double.NaN);
    }

    private static Field getCachedValueField() throws NoSuchFieldException {
        Field field = cachedValueField;
        if (field == null) {
            field = Caching.class.getDeclaredField("cachedValue");
            field.setAccessible(true);
            cachedValueField = field;
        }
        return field;
    }
}
