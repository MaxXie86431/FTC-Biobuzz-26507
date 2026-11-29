package org.firstinspires.ftc.teamcode.utils;

import android.content.Context;

import com.qualcomm.robotcore.util.WebHandlerManager;

import org.firstinspires.ftc.ftccommon.external.WebHandlerRegistrar;
import org.firstinspires.ftc.robotcore.internal.system.AppUtil;

import java.io.File;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

import fi.iki.elonen.NanoHTTPD;

/** Lists CSVs on the existing Robot Controller web server; downloads use its built-in file handler. */
public final class FlywheelLogDownloads {
    public static final String PATH = "/flywheel-logs";
    public static final String CONTROL_HUB_URL = "http://192.168.43.1:8080" + PATH;
    public static final File DIRECTORY = new File(AppUtil.ROBOT_DATA_DIR, "flywheel");

    private FlywheelLogDownloads() {}

    @WebHandlerRegistrar
    public static void register(Context context, WebHandlerManager manager) {
        manager.register(PATH, session -> {
            File[] files = DIRECTORY.listFiles((directory, name) -> name.endsWith(".csv")
                    && new File(directory, name).isFile());
            if (files == null) {
                files = new File[0];
            }
            Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed());
            StringBuilder html = new StringBuilder("<!doctype html><html lang=\"en\"><head>"
                    + "<meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width\">"
                    + "<title>Flywheel CSV logs</title></head><body>"
                    + "<h1>Flywheel CSV logs</h1><p>Newest first. Stop the logging TeleOp before downloading "
                    + "to get the complete run.</p><p><a href=\"/flywheel-logs\">Refresh list</a></p><ul>");
            for (File file : files) {
                String relativePath = "FIRST/data/flywheel/" + file.getName();
                html.append("<li><a href=\"/downloadFile?name=")
                        .append(urlEncode(relativePath)).append("\">")
                        .append(escapeHtml(file.getName())).append("</a> (")
                        .append(String.format(Locale.US, "%.1f KB", file.length() / 1024.0))
                        .append(")</li>");
            }
            html.append("</ul>");
            if (files.length == 0) {
                html.append("<p>No logs yet. Run <strong>Flywheel CSV Logger</strong> and press Play.</p>");
            }
            html.append("</body></html>");
            NanoHTTPD.Response response = NanoHTTPD.newFixedLengthResponse(
                    NanoHTTPD.Response.Status.OK, "text/html; charset=utf-8", html.toString());
            response.addHeader("Cache-Control", "no-store");
            return response;
        });
    }

    private static String urlEncode(String value) throws UnsupportedEncodingException {
        return URLEncoder.encode(value, "UTF-8");
    }

    private static String escapeHtml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
