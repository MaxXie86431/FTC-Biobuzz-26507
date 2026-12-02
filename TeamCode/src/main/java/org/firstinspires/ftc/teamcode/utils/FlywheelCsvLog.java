package org.firstinspires.ftc.teamcode.utils;

import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** One CSV per run, flushed every second and when the OpMode stops. */
public final class FlywheelCsvLog implements Closeable {
    private final File file;
    private final BufferedWriter writer;
    private double lastFlushSeconds;
    private long samples;

    public FlywheelCsvLog(File directory) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Cannot create log folder: " + directory);
        }
        SimpleDateFormat timestamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS'Z'", Locale.US);
        timestamp.setTimeZone(TimeZone.getTimeZone("UTC"));
        file = File.createTempFile("flywheel-" + timestamp.format(new Date()) + "-", ".csv", directory);
        writer = new BufferedWriter(new OutputStreamWriter(
                new FileOutputStream(file), StandardCharsets.UTF_8));
        try {
            writer.write("elapsed_s,hub_voltage_v,motor_enabled,power_setting,requested_voltage_v,"
                    + "commanded_duty_cycle,estimated_motor_voltage_v,motor_1_rpm,motor_2_rpm,hood_position\n");
            writer.flush();
        } catch (IOException e) {
            try {
                writer.close();
            } catch (IOException closeError) {
                e.addSuppressed(closeError);
            }
            throw e;
        }
    }

    public void sample(double elapsedSeconds, double hubVoltage, boolean enabled, double powerSetting,
                       double requestedVoltage, double dutyCycle, double rpm1, double rpm2,
                       double hoodPosition) throws IOException {
        writer.write(String.format(Locale.US, "%.3f,%.4f,%d,%.4f,%.4f,%.4f,%.4f,%.2f,%.2f,%.4f\n",
                elapsedSeconds, hubVoltage, enabled ? 1 : 0, powerSetting, requestedVoltage,
                dutyCycle, hubVoltage * dutyCycle, rpm1, rpm2, hoodPosition));
        samples++;
        if (elapsedSeconds - lastFlushSeconds >= 1.0) {
            writer.flush();
            lastFlushSeconds = elapsedSeconds;
        }
    }

    public File getFile() {
        return file;
    }

    public long getSamples() {
        return samples;
    }

    @Override
    public void close() throws IOException {
        writer.close();
    }
}
