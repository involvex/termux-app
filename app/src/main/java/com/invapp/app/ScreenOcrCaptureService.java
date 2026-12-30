package com.invapp.app;

import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import com.invapp.R;

/**
 * Started service that owns the delayed Screen OCR capture kicked off by
 * {@link ScreenOcrTileService}. TileService is unbound when the shade closes,
 * so the 10s wait cannot live on a daemon thread of the tile.
 */
@RequiresApi(api = Build.VERSION_CODES.N)
public class ScreenOcrCaptureService extends Service {

    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        Thread worker = new Thread(() -> {
            String result = ScreenOcrTileService.runDelayedOcr();
            mMainHandler.post(() -> {
                Toast.makeText(ScreenOcrCaptureService.this,
                    result != null ? result : getString(R.string.tile_screen_ocr_missing),
                    Toast.LENGTH_LONG).show();
                ScreenOcrTileService.markCaptureFinished(ScreenOcrCaptureService.this);
                stopSelf(startId);
            });
        }, "invapp-screen-ocr-capture");
        worker.start();
        return START_NOT_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
