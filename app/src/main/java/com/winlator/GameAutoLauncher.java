package com.winlator;

import android.content.Intent;

import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.core.AppUtils;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;

/**
 * Starts one specific game automatically when the app opens.
 * Settings come from assets/game.json. If that file is missing or exePath is empty,
 * the app behaves like normal Winlator.
 */
public abstract class GameAutoLauncher {
    public static void log(String message) {
        try (java.io.FileWriter writer = new java.io.FileWriter(new File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "winlator-debug.txt"), true)) {
            writer.write(new java.util.Date()+" "+message+"\n");
        }
        catch (Exception e) {}
    }

    private static String readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int length;
        while ((length = in.read(buffer)) != -1) out.write(buffer, 0, length);
        return out.toString("UTF-8");
    }

    // Settings live in Download/winlator-game.json so they can be edited on the phone without rebuilding.
    // On first run the file is created from the copy inside the APK (assets/game.json).
    private static JSONObject loadConfig(MainActivity activity) {
        File external = new File(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), "winlator-game.json");
        try {
            if (external.isFile()) {
                try (InputStream in = new java.io.FileInputStream(external)) {
                    return new JSONObject(readAll(in));
                }
            }
        }
        catch (Exception e) {
            log("launcher: could not read "+external+": "+e);
        }

        try (InputStream in = activity.getAssets().open("game.json")) {
            String text = readAll(in);
            if (!external.exists()) {
                try (java.io.FileWriter writer = new java.io.FileWriter(external)) {
                    writer.write(text);
                }
                catch (Exception e) {}
            }
            return new JSONObject(text);
        }
        catch (Exception e) {
            return null;
        }
    }

    public static void run(final MainActivity activity) {
        log("launcher: start");
        final JSONObject config = loadConfig(activity);
        if (config == null) { log("launcher: game.json not readable"); return; }

        if (!config.optBoolean("autoLaunch", true)) { log("launcher: autoLaunch is off"); return; }

        final String exePath = config.optString("exePath", "");
        if (exePath.isEmpty()) return;
        log("launcher: exePath="+exePath+" exists="+new File(exePath).isFile());
        if (!new File(exePath).isFile()) {
            AppUtils.showToast(activity, "Game file not found: "+exePath);
            return;
        }

        // Winlator stores the driver as "<vulkan driver>,<opengl driver>", e.g. "turnip,gladio"
        String graphicsDriver = config.optString("graphicsDriver", "turnip,gladio");
        if (!graphicsDriver.contains(",")) graphicsDriver += ",gladio";

        final ContainerManager manager = new ContainerManager(activity);
        final String name = config.optString("name", "Game");
        for (Container existing : manager.getContainers()) {
            if (name.equals(existing.getName())) {
                if (!existing.getGraphicsDriver().contains(",")) existing.setGraphicsDriver(graphicsDriver);
                existing.setScreenSize(config.optString("screenSize", existing.getScreenSize()));
                existing.saveData();
                log("launcher: using existing container "+existing.id);
                launch(activity, existing, exePath);
                return;
            }
        }

        try {
            JSONObject data = new JSONObject();
            data.put("name", name);
            data.put("screenSize", config.optString("screenSize", "640x480"));
            data.put("graphicsDriver", graphicsDriver);
            data.put("dxwrapper", config.optString("dxwrapper", "dxvk"));
            data.put("box64Preset", config.optString("box64Preset", "INTERMEDIATE"));

            manager.createContainerAsync(data, (created) -> {
                log("launcher: created container "+(created != null ? created.id : -1));
                if (created != null) launch(activity, created, exePath);
                else AppUtils.showToast(activity, "Unable to create the game container");
            });
        }
        catch (Exception e) {}
    }

    private static void launch(MainActivity activity, Container container, String exePath) {
        log("launcher: starting XServerDisplayActivity container="+container.id+" driver="+container.getGraphicsDriver());
        Intent intent = new Intent(activity, XServerDisplayActivity.class);
        intent.putExtra("container_id", container.id);
        intent.putExtra("exec_path", exePath);
        activity.startActivity(intent);
    }
}
