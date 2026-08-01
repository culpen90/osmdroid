package org.osmdroid.tileprovider;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.Log;

import org.osmdroid.api.IMapView;
import org.osmdroid.tileprovider.modules.ConfigurablePriorityThreadFactory;

import java.util.LinkedList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class BitmapPool {

    private final LinkedList<Bitmap> mPool = new LinkedList<>();
    private final ExecutorService mExecutor = Executors.newFixedThreadPool(1,
            new ConfigurablePriorityThreadFactory(Thread.MIN_PRIORITY, getClass().getName()));

    //singleton: begin
    private BitmapPool() {
    }

    private static final BitmapPool sInstance = new BitmapPool();

    public static BitmapPool getInstance() {
        return sInstance;
    }
    //singleton: end

    public void returnDrawableToPool(ReusableBitmapDrawable drawable) {
        Bitmap b = drawable.tryRecycle();
        if (b != null && !b.isRecycled() && b.isMutable() && b.getConfig() != null) {
            synchronized (mPool) {
                mPool.addLast(b);
            }
        } else if (b != null) {
            Log.d(IMapView.LOGTAG, "Rejected bitmap from being added to BitmapPool.");
        }
    }

    /**
     * @deprecated As of 6.0.2, use
     * {@link #applyReusableOptions(BitmapFactory.Options, int, int)} instead.
     */
    @Deprecated
    public void applyReusableOptions(final BitmapFactory.Options aBitmapOptions) {
        // We can not guarantee a bitmap can be reused without knowing the dimensions, so always
        // return null in inBitmap
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
            aBitmapOptions.inBitmap = null;
            aBitmapOptions.inSampleSize = 1;
            aBitmapOptions.inMutable = true;
        }
    }

    public void applyReusableOptions(final BitmapFactory.Options aBitmapOptions, final int width, final int height) {
        final Bitmap.Config bitmapConfig = aBitmapOptions.inPreferredConfig != null
                ? aBitmapOptions.inPreferredConfig : Bitmap.Config.ARGB_8888;
        applyReusableOptions(aBitmapOptions, width, height, bitmapConfig);
    }

    /**
     * Applies bitmap reuse options for a bitmap with the requested dimensions and configuration.
     *
     * @param aBitmapConfig a mutable bitmap configuration
     * @throws IllegalArgumentException if the bitmap configuration is null or hardware-backed
     * @since 6.1.21
     */
    public void applyReusableOptions(final BitmapFactory.Options aBitmapOptions, final int width,
                                     final int height, final Bitmap.Config aBitmapConfig) {
        // Avoid linking the API 26-only enum constant from this API 8-compatible class.
        if (aBitmapConfig == null || "HARDWARE".equals(aBitmapConfig.name())) {
            throw new IllegalArgumentException("Bitmap config must support mutable bitmaps");
        }
        aBitmapOptions.inPreferredConfig = aBitmapConfig;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
            // This could be optimized for KK and up, as from there on the only requirement is that
            // the reused bitmap's allocatedbytes are >= the size of new one. Since the pool is
            // almost only used for tiles of the same dimensions, the gains will probably be small.
            aBitmapOptions.inBitmap = obtainSizedBitmapFromPool(width, height, aBitmapConfig);
            aBitmapOptions.inSampleSize = 1;
            aBitmapOptions.inMutable = true;
        }
    }

    /**
     * @deprecated As of 6.0.2, use
     * {@link #obtainSizedBitmapFromPool(int, int)} instead.
     */
    @Deprecated
    public Bitmap obtainBitmapFromPool() {
        synchronized (mPool) {
            if (mPool.isEmpty()) {
                return null;
            } else {
                final Bitmap bitmap = mPool.removeFirst();
                if (bitmap.isRecycled()) {
                    return obtainBitmapFromPool(); // recurse
                } else {
                    return bitmap;
                }
            }
        }
    }

    /**
     * Obtains an {@link Bitmap.Config#ARGB_8888} bitmap with the requested dimensions.
     */
    public Bitmap obtainSizedBitmapFromPool(final int aWidth, final int aHeight) {
        return obtainSizedBitmapFromPool(aWidth, aHeight, Bitmap.Config.ARGB_8888);
    }

    /**
     * Obtains a bitmap with the requested dimensions and configuration.
     *
     * @param aBitmapConfig the exact bitmap configuration to match
     * @throws IllegalArgumentException if the bitmap configuration is null
     * @since 6.1.21
     */
    public Bitmap obtainSizedBitmapFromPool(final int aWidth, final int aHeight,
                                            final Bitmap.Config aBitmapConfig) {
        if (aBitmapConfig == null) {
            throw new IllegalArgumentException("Bitmap config must not be null");
        }
        synchronized (mPool) {
            if (mPool.isEmpty()) {
                return null;
            } else {
                for (final Bitmap bitmap : mPool) {
                    if (bitmap.isRecycled()) {
                        mPool.remove(bitmap);
                        return obtainSizedBitmapFromPool(
                                aWidth, aHeight, aBitmapConfig); // recurse to prevent ConcurrentModificationException
                    } else if (bitmap.getWidth() == aWidth && bitmap.getHeight() == aHeight
                            && bitmap.getConfig() == aBitmapConfig) {
                        mPool.remove(bitmap);
                        return bitmap;
                    }
                }
            }
        }

        return null;
    }

    public void clearBitmapPool() {
        synchronized (sInstance.mPool) {
            while (!sInstance.mPool.isEmpty()) {
                Bitmap bitmap = sInstance.mPool.remove();
                bitmap.recycle();
            }
        }
    }

    /**
     * @since 6.0.0
     * The same code was duplicated in many places: now there's a unique entry point and it's async
     */
    public void asyncRecycle(final Drawable pDrawable) {
        if (pDrawable == null) {
            return;
        }
        mExecutor.execute(new Runnable() {
            @Override
            public void run() {
                syncRecycle(pDrawable);
            }
        });
    }

    /**
     * @since 6.0.0
     */
    private void syncRecycle(final Drawable pDrawable) {
        if (pDrawable == null) {
            return;
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.GINGERBREAD_MR1) {
            if (pDrawable instanceof BitmapDrawable) {
                final Bitmap bitmap = ((BitmapDrawable) pDrawable).getBitmap();
                if (bitmap != null) {
                    bitmap.recycle();
                }
            }
        }
        if (pDrawable instanceof ReusableBitmapDrawable) {
            returnDrawableToPool((ReusableBitmapDrawable) pDrawable);
        }
    }
}
