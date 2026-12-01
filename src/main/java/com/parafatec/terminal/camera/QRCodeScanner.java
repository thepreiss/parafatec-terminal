package com.parafatec.terminal.camera;

import android.hardware.Camera;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

@SuppressWarnings("deprecation")
public class QRCodeScanner implements Camera.PreviewCallback {

    private final MultiFormatReader multiFormatReader;
    private final Handler mainHandler;
    private final OnQRCodeScannedListener listener;
    private volatile boolean isScanning = true;
    private long lastScanTime = 0;
    private String lastResultText = "";
    // Cache das dimensões para não chamar camera.getParameters() em cada frame
    private int cachedWidth = 0;
    private int cachedHeight = 0;
    private int frameCount = 0;

    public interface OnQRCodeScannedListener {
        void onQRCodeScanned(String text);
    }

    public QRCodeScanner(OnQRCodeScannedListener listener) {
        this.listener = listener;
        this.multiFormatReader = new MultiFormatReader();
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public void setScanning(boolean scanning) {
        this.isScanning = scanning;
        if (scanning) {
            // NÃO resetar lastScanTime aqui — deixa o scanner pronto para ler imediatamente
            lastResultText = "";
        }
    }

    public boolean isScanning() {
        return isScanning;
    }

    public void setPreviewSize(int width, int height) {
        this.cachedWidth = width;
        this.cachedHeight = height;
        Log.d("QRCodeScanner", "Preview size set: " + width + "x" + height);
    }

    @Override
    public void onPreviewFrame(byte[] data, Camera camera) {
        frameCount++;
        if (frameCount % 30 == 0) {
            Log.d("QRCodeScanner", "Frame #" + frameCount + " isScanning=" + isScanning + " size=" + (data != null ? data.length : 0));
        }

        if (!isScanning || data == null) return;

        long now = System.currentTimeMillis();
        if (now - lastScanTime < 300) return; // 300ms entre tentativas

        // Usar dimensões cacheadas; se não disponível, buscar da câmera (uma vez)
        int width = cachedWidth;
        int height = cachedHeight;
        if (width == 0 || height == 0) {
            try {
                Camera.Parameters parameters = camera.getParameters();
                Camera.Size size = parameters.getPreviewSize();
                cachedWidth = size.width;
                cachedHeight = size.height;
                width = cachedWidth;
                height = cachedHeight;
                Log.d("QRCodeScanner", "Cached preview size: " + width + "x" + height);
            } catch (Exception e) {
                return; // Se falhar, tenta no próximo frame
            }
        }

        // Verificar se o buffer tem o tamanho esperado (YUV NV21 = W*H*1.5)
        if (data.length < width * height) {
            Log.w("QRCodeScanner", "Buffer menor que esperado: " + data.length + " vs " + (width * height));
            return;
        }

        lastScanTime = now;

        try {
            PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(
                    data, width, height, 0, 0, width, height, false);

            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
            Result result = multiFormatReader.decodeWithState(bitmap);
            final String text = result.getText();

            // Evitar spam do mesmo QR Code por 3 segundos
            if (text.equals(lastResultText)) {
                return;
            }

            lastResultText = text;
            Log.d("QRCodeScanner", "QR decoded: " + text);

            mainHandler.post(new Runnable() {
                @Override
                public void run() {
                    if (listener != null) {
                        listener.onQRCodeScanned(text);
                    }
                }
            });

        } catch (ReaderException re) {
            // Nenhum QR Code no frame — normal, não logar
        } catch (Exception e) {
            Log.e("QRCodeScanner", "Unexpected error", e);
        } finally {
            multiFormatReader.reset();
        }
    }
}
