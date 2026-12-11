package com.myra.ai;

import android.content.Context;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.Handler;
import android.os.Looper;

/** Camera2 torch mode se flashlight on/off. */
public class FlashlightController {
    private final CameraManager manager;
    private String cameraId;
    private volatile boolean on;

    private final CameraManager.TorchCallback torchCallback = new CameraManager.TorchCallback() {
        @Override
        public void onTorchModeChanged(String id, boolean enabled) {
            if (id.equals(cameraId)) on = enabled;
        }
    };

    public FlashlightController(Context ctx) {
        manager = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
        try {
            if (manager != null) {
                for (String id : manager.getCameraIdList()) {
                    CameraCharacteristics c = manager.getCameraCharacteristics(id);
                    Boolean flash = c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                    if (flash != null && flash) {
                        cameraId = id;
                        if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) break;
                    }
                }
                if (cameraId != null) {
                    manager.registerTorchCallback(torchCallback, new Handler(Looper.getMainLooper()));
                }
            }
        } catch (CameraAccessException | RuntimeException ignored) {
            cameraId = null;
        }
    }

    public boolean hasFlash() { return cameraId != null; }

    public boolean isOn() { return on; }

    /** @return true agar command bhej di gayi. */
    public boolean set(boolean enable) throws CameraAccessException {
        if (cameraId == null || manager == null) return false;
        manager.setTorchMode(cameraId, enable);
        on = enable;
        return true;
    }
}
