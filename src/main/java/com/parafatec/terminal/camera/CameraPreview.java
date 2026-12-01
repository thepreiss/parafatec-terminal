package com.parafatec.terminal.camera;

import android.content.Context;
import android.hardware.Camera;
import android.util.AttributeSet;
import android.util.Log;
import android.view.SurfaceHolder;
import android.view.SurfaceView;

import java.io.IOException;
import java.util.List;

@SuppressWarnings("deprecation")
public class CameraPreview extends SurfaceView implements SurfaceHolder.Callback {
    private SurfaceHolder mHolder;
    private Camera mCamera;
    private Camera.PreviewCallback mPreviewCallback;

    public CameraPreview(Context context, AttributeSet attrs) {
        super(context, attrs);
        mHolder = getHolder();
        mHolder.addCallback(this);
        // deprecated setting, but required on Android versions prior to 3.0
        mHolder.setType(SurfaceHolder.SURFACE_TYPE_PUSH_BUFFERS);
    }

    public void setCamera(Camera camera, Camera.PreviewCallback callback) {
        Log.d("CameraPreview", "setCamera called. Camera is null? " + (camera == null));
        this.mPreviewCallback = callback;
        this.mCamera = camera;
        
        if (mCamera != null) {
            try {
                // Se o holder já tiver uma superfície, configuramos agora.
                // Se não, o surfaceCreated fará isso depois.
                if (mHolder.getSurface() != null) {
                    mCamera.setPreviewDisplay(mHolder);
                    setupCameraParameters();
                    registerCallback();
                }
            } catch (IOException e) {
                Log.e("CameraPreview", "Error setting camera display: " + e.getMessage());
            }
        }
    }

    private void setupCameraParameters() {
        if (mCamera == null) return;
        try {
            Camera.Parameters parameters = mCamera.getParameters();
            List<String> focusModes = parameters.getSupportedFocusModes();
            if (focusModes != null) {
                if (focusModes.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                    parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
                } else if (focusModes.contains(Camera.Parameters.FOCUS_MODE_AUTO)) {
                    parameters.setFocusMode(Camera.Parameters.FOCUS_MODE_AUTO);
                }
            }
            mCamera.setParameters(parameters);
            mCamera.startPreview();
            Log.d("CameraPreview", "startPreview executed");
            
            // Passar dimensões confirmadas para o scanner evitar getParameters() por frame
            if (mPreviewCallback instanceof com.parafatec.terminal.camera.QRCodeScanner) {
                Camera.Size size = parameters.getPreviewSize();
                ((com.parafatec.terminal.camera.QRCodeScanner) mPreviewCallback)
                    .setPreviewSize(size.width, size.height);
                Log.d("CameraPreview", "Preview size sent to scanner: " + size.width + "x" + size.height);
            }
        } catch (Exception e) {
            Log.e("CameraPreview", "Error setting camera parameters", e);
        }
    }

    private void registerCallback() {
        if (mCamera != null && mPreviewCallback != null) {
            mCamera.setPreviewCallback(mPreviewCallback);
            Log.d("CameraPreview", "Preview callback registered via CameraPreview");
        }
    }

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        Log.d("CameraPreview", "surfaceCreated called");
        try {
            if (mCamera != null) {
                mCamera.setPreviewDisplay(holder);
                setupCameraParameters();
                registerCallback();
            }
        } catch (IOException e) {
            Log.e("CameraPreview", "Error in surfaceCreated", e);
        }
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        Log.d("CameraPreview", "surfaceDestroyed called");
        if (mCamera != null) {
            try {
                mCamera.setPreviewCallback(null);
                mCamera.stopPreview();
            } catch (Exception e) {}
        }
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
        Log.d("CameraPreview", "surfaceChanged called");
        if (mHolder.getSurface() == null) return;

        try {
            if (mCamera != null) {
                mCamera.stopPreview();
                mCamera.setPreviewDisplay(mHolder);
                setupCameraParameters();
                registerCallback();
            }
        } catch (Exception e) {
            Log.e("CameraPreview", "Error in surfaceChanged", e);
        }
    }
}
